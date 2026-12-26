/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.backend.scope.api;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import de.greluc.krt.profit.basetool.backend.identity.api.Role;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserReconciliationService;
import de.greluc.krt.profit.basetool.backend.identity.api.events.AccountErasedEvent;
import de.greluc.krt.profit.basetool.backend.identity.api.events.MemberDepartedEvent;
import de.greluc.krt.profit.basetool.backend.identity.api.events.UserRolesChangedEvent;
import de.greluc.krt.profit.basetool.backend.kernel.FirstAtCommit;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitCascadeService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthoritiesCacheProperties;
import de.greluc.krt.profit.basetool.backend.platform.api.ClientDirectory;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.convert.converter.Converter;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Translates a Keycloak JWT into the authorities checked by {@code @PreAuthorize}.
 *
 * <p>Merges the roles stored in {@code user_roles} as {@code ROLE_*}, their local permissions, and
 * flat and contextual logistician / mission-manager roles derived from org-unit memberships; the
 * token's {@code realm_access} claim grants nothing (REQ-SEC-088). The stored {@code ADMIN} role
 * confers its authorities only when the token's {@value #AUTHENTICATION_METHODS_CLAIM} claim lists
 * {@value #SECOND_FACTOR_METHOD} (REQ-SEC-082). Each miss syncs the local user via {@link
 * UserReconciliationService#syncUser(Jwt)}, retrying optimistic-lock conflicts up to {@value
 * #MAX_SYNC_ATTEMPTS} times before rejecting with {@link AuthenticationServiceException}. A
 * committed role change, deletion or departure evicts the member's cached authorities; a deleted or
 * disabled account is refused by the reconciliation and nothing is cached for it.
 */
@Component
@Slf4j
public class CustomJwtGrantedAuthoritiesConverter
    implements Converter<Jwt, Collection<GrantedAuthority>> {

  private static final int MAX_SYNC_ATTEMPTS = 3;

  /**
   * The single authority a machine identity carries (ADR-0129). It grants nothing on its own; the
   * gateway's access comes from the member it acts for.
   */
  public static final String GATEWAY_AUTHORITY = "ROLE_INGEST_GATEWAY";

  private static final long RETRY_BACKOFF_MILLIS = 50L;

  /** The authority a seat needs its holder to carry before it confers anything (ADR-0300). */
  private static final GrantedAuthority KRT_MEMBER_AUTHORITY =
      new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER));

  /** The lone authority of a pending or rejected registration (REQ-SEC-017). */
  private static final GrantedAuthority PENDING_APPROVAL_AUTHORITY =
      new SimpleGrantedAuthority(Roles.PENDING_APPROVAL_MARKER);

  /**
   * The authority that stands in for a stored {@code ADMIN} role the token does not unlock
   * (REQ-SEC-082).
   */
  private static final GrantedAuthority ADMIN_SECOND_FACTOR_REQUIRED_AUTHORITY =
      new SimpleGrantedAuthority(Roles.ADMIN_SECOND_FACTOR_REQUIRED_MARKER);

  /**
   * The token claim that lists the authentication methods the identity provider attests, a JSON
   * array of strings (RFC 8176); Keycloak's AMR mapper on the {@code basetool-frontend} client
   * emits it.
   */
  public static final String AUTHENTICATION_METHODS_CLAIM = "amr";

  /** The {@value #AUTHENTICATION_METHODS_CLAIM} value of a passed one-time-password step. */
  public static final String SECOND_FACTOR_METHOD = "otp";

  /** Upper bound on distinct cached {@code (sub, session, azp, claims)} entries. */
  private static final long AUTHORITIES_CACHE_MAX_SIZE = 10_000;

  /**
   * The {@code cache} tag the memoisation is published under ({@code cache_gets_total{result}},
   * {@code cache_size}, {@code cache_evictions_total}), next to the Spring-managed caches of {@code
   * CacheConfig} — so the Spring-apps dashboard's hit-ratio panels and the {@code CacheHitRatioLow}
   * / {@code CacheSizeEvictionsHigh} alerts cover it without a rule of their own.
   */
  static final String AUTHORITIES_CACHE_NAME = "jwt-authorities";

  /**
   * Claims that change on every token of the same session and are excluded from the claims
   * fingerprint, so a refreshed token hits the cache.
   */
  private static final Set<String> PER_TOKEN_CLAIMS = Set.of("iat", "exp", "nbf", "jti");

  private final UserReconciliationService userReconciliationService;
  private final ClientDirectory clientDirectory;
  private final OrgUnitMembershipRepository orgUnitMembershipRepository;
  private final OrgUnitCascadeService orgUnitCascadeService;

  /**
   * Per-session cache of the assembled authority collection (ADR-0174).
   *
   * <p>Keyed by {@link #authoritiesCacheKey(Jwt)} for the configured {@link
   * AuthoritiesCacheProperties#ttl() TTL}. Only successful results are cached, as immutable copies.
   */
  private final MemberAuthoritiesCache authoritiesCache;

  /** Counts {@link ScopeMetricNames#ADMIN_SECOND_FACTOR_WITHHELD}. */
  private final Counter adminSecondFactorWithheld;

  /**
   * Creates the converter and sizes its authorities cache from {@code
   * app.security.authorities-cache.ttl}.
   *
   * @param userReconciliationService creates or updates the local {@code app_user} row on a cache
   *     miss
   * @param clientDirectory answers whether the token's client is an ingest gateway (ADR-0129)
   * @param orgUnitMembershipRepository reads the memberships behind the officer authorities
   * @param orgUnitCascadeService expands a leadership membership down the org-unit tree
   * @param authoritiesCacheProperties supplies the cache TTL
   * @param meterRegistry binds the cache meters under {@code cache=}{@value
   *     #AUTHORITIES_CACHE_NAME} and the {@link ScopeMetricNames#ADMIN_SECOND_FACTOR_WITHHELD}
   *     counter
   */
  public CustomJwtGrantedAuthoritiesConverter(
      @NonNull UserReconciliationService userReconciliationService,
      @NonNull ClientDirectory clientDirectory,
      @NonNull OrgUnitMembershipRepository orgUnitMembershipRepository,
      @NonNull OrgUnitCascadeService orgUnitCascadeService,
      @NonNull AuthoritiesCacheProperties authoritiesCacheProperties,
      @NonNull MeterRegistry meterRegistry) {
    this.userReconciliationService = userReconciliationService;
    this.clientDirectory = clientDirectory;
    this.orgUnitMembershipRepository = orgUnitMembershipRepository;
    this.orgUnitCascadeService = orgUnitCascadeService;
    Cache<String, Collection<GrantedAuthority>> entries =
        Caffeine.newBuilder()
            .maximumSize(AUTHORITIES_CACHE_MAX_SIZE)
            .expireAfterWrite(authoritiesCacheProperties.ttl())
            .recordStats()
            .build();
    CaffeineCacheMetrics.monitor(meterRegistry, entries, AUTHORITIES_CACHE_NAME);
    this.authoritiesCache = new MemberAuthoritiesCache(entries);
    this.adminSecondFactorWithheld =
        Counter.builder(ScopeMetricNames.ADMIN_SECOND_FACTOR_WITHHELD)
            .description("Authority assemblies that withheld the stored Admin role (REQ-SEC-082)")
            .register(meterRegistry);
  }

  /**
   * Resolves the authorities for {@code jwt}, cached per {@code (sub, session, azp, claims)} for
   * the configured TTL (ADR-0174); a miss or an unkeyable token runs {@link
   * #assembleAuthorities(Jwt)}.
   *
   * <p>A pending-approval verdict is never cached, so an approval applies on the caller's next
   * request within the same Keycloak session (REQ-SEC-056). A token with and one without the
   * second-factor attestation are separate entries, so a withheld Admin role is never served to a
   * step-up token and never the other way round.
   *
   * @param jwt the validated Keycloak access token
   * @return the authorities checked against {@code @PreAuthorize}
   */
  @Override
  public Collection<GrantedAuthority> convert(@NonNull Jwt jwt) {
    String cacheKey = authoritiesCacheKey(jwt);
    if (cacheKey != null) {
      Collection<GrantedAuthority> cached = authoritiesCache.find(cacheKey);
      if (cached != null) {
        return cached;
      }
    }
    long evictionsBefore = authoritiesCache.evictions();
    Collection<GrantedAuthority> authorities = List.copyOf(assembleAuthorities(jwt));
    if (cacheKey != null && !authorities.contains(PENDING_APPROVAL_AUTHORITY)) {
      authoritiesCache.storeUnlessEvictedSince(evictionsBefore, cacheKey, authorities);
    }
    return authorities;
  }

  /**
   * Builds the cache key {@code sub | session | azp | claims-fingerprint}, or {@code null} to
   * bypass the cache.
   *
   * <p>The session is {@code sid}, falling back to {@code issuedAt}; a token with neither, or
   * without {@code sub}, is not cached. {@code azp} is part of the key because the assembly reads
   * it for the gateway check. The fingerprint covers the {@value #AUTHENTICATION_METHODS_CLAIM}
   * claim, so a step-up token that attests {@value #SECOND_FACTOR_METHOD} never hits the entry of
   * the same session's token without it. The subject is lower-cased, so {@link #onRolesChanged}
   * finds every entry of one member by its prefix.
   *
   * @param jwt the access token
   * @return the cache key, or {@code null} to bypass caching
   */
  @Nullable
  static String authoritiesCacheKey(@NonNull Jwt jwt) {
    String sub = jwt.getSubject();
    if (sub == null) {
      return null;
    }
    String sid = jwt.getClaimAsString("sid");
    String session;
    if (sid != null && !sid.isBlank()) {
      session = "sid:" + sid;
    } else {
      Instant issuedAt = jwt.getIssuedAt();
      if (issuedAt == null) {
        return null;
      }
      session = "iat:" + issuedAt.toEpochMilli();
    }
    return keyPrefix(sub)
        + session
        + '|'
        + jwt.getClaimAsString("azp")
        + '|'
        + claimsFingerprint(jwt);
  }

  /**
   * The prefix every cache key of one subject starts with.
   *
   * @param subject the token subject, which is the member's id
   * @return the lower-cased subject followed by the separator
   */
  private static String keyPrefix(@NonNull String subject) {
    return subject.toLowerCase(Locale.ROOT) + '|';
  }

  /**
   * Drops every cached authority set of a member whose role set changed, at the commit of the
   * change, so the member's next request is assembled from the new {@code user_roles}.
   *
   * @param event the role change
   */
  @EventListener
  @Order(Ordered.HIGHEST_PRECEDENCE)
  public void onRolesChanged(@NonNull UserRolesChangedEvent event) {
    FirstAtCommit.run(() -> authoritiesCache.evict(event.userId()));
  }

  /**
   * Drops every cached authority set of a deleted account at the commit of the deletion, so a
   * still-valid token of it reaches the reconciliation again and is refused (REQ-DATA-048).
   *
   * @param event the deletion
   */
  @EventListener
  @Order(Ordered.HIGHEST_PRECEDENCE)
  public void onAccountErased(@NonNull AccountErasedEvent event) {
    FirstAtCommit.run(() -> authoritiesCache.evict(event.userId()));
  }

  /**
   * Drops every cached authority set of a departed member at the commit of the departure, so a
   * still-valid token of an account disabled in Keycloak reaches the reconciliation again and is
   * refused instead of being served from the cache (REQ-SEC-088).
   *
   * @param event the departure
   */
  @EventListener
  @Order(Ordered.HIGHEST_PRECEDENCE)
  public void onMemberDeparted(@NonNull MemberDepartedEvent event) {
    FirstAtCommit.run(() -> authoritiesCache.evict(event.userId()));
  }

  /**
   * Hashes the token's claims, minus {@link #PER_TOKEN_CLAIMS}, into a hex SHA-256 digest over an
   * unambiguous canonical rendering.
   *
   * @param jwt the access token
   * @return the lower-case hex digest
   */
  private static String claimsFingerprint(@NonNull Jwt jwt) {
    Map<String, Object> claims = new TreeMap<>(jwt.getClaims());
    claims.keySet().removeAll(PER_TOKEN_CLAIMS);
    StringBuilder canonical = new StringBuilder(512);
    appendCanonical(canonical, claims);
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256")
              .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is unavailable", e);
    }
  }

  /**
   * Appends an unambiguous rendering of one claim value: {@code m{k=v;…}} for a map with sorted
   * keys, {@code l[v;…]} for a collection, {@code s<len>:text} for anything else and {@code n} for
   * {@code null}.
   *
   * @param out the buffer to append to
   * @param value the claim value; may be {@code null}
   */
  private static void appendCanonical(@NonNull StringBuilder out, @Nullable Object value) {
    switch (value) {
      case null -> out.append('n');
      case Map<?, ?> map -> {
        Map<String, Object> sorted = new TreeMap<>();
        map.forEach((k, v) -> sorted.put(String.valueOf(k), v));
        out.append("m{");
        sorted.forEach((k, v) -> {
          appendCanonical(out, k);
          out.append('=');
          appendCanonical(out, v);
          out.append(';');
        });
        out.append('}');
      }
      case Collection<?> collection -> {
        out.append("l[");
        for (Object element : collection) {
          appendCanonical(out, element);
          out.append(';');
        }
        out.append(']');
      }
      default -> {
        String text = String.valueOf(value);
        out.append('s').append(text.length()).append(':').append(text);
      }
    }
  }

  /**
   * Assembles the authorities from scratch: syncs the local user (retrying on optimistic-lock
   * contention), returns {@code ROLE_PENDING_APPROVAL} for a non-approved registration, and
   * otherwise merges stored-role, permission and membership-derived authorities, withholding the
   * {@code ADMIN} role from a token that attests no second factor.
   *
   * @param jwt the access token
   * @return the freshly assembled authorities
   */
  private Collection<GrantedAuthority> assembleAuthorities(@NonNull Jwt jwt) {
    if (clientDirectory.isGatewayClient(jwt.getClaimAsString("azp"))) {
      return List.of(new SimpleGrantedAuthority(GATEWAY_AUTHORITY));
    }
    boolean adminConfers = attestsSecondFactor(jwt);
    ObjectOptimisticLockingFailureException lastLockingFailure = null;
    for (int attempt = 1; attempt <= MAX_SYNC_ATTEMPTS; attempt++) {
      try {
        return assembleFor(userReconciliationService.syncUser(jwt), adminConfers);
      } catch (ObjectOptimisticLockingFailureException e) {
        lastLockingFailure = e;
        int attemptsLeft = MAX_SYNC_ATTEMPTS - attempt;
        log.warn(
            "Optimistic locking failure during user sync (attempt {}/{}). Attempts left: {}",
            attempt,
            MAX_SYNC_ATTEMPTS,
            attemptsLeft);
        if (attemptsLeft > 0) {
          try {
            Thread.sleep(RETRY_BACKOFF_MILLIS);
          } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new AuthenticationServiceException(
                "User authority sync interrupted while retrying after optimistic locking failure",
                ie);
          }
        }
      }
    }

    log.error(
        "Failed to sync user authorities after {} attempts due to repeated optimistic locking"
            + " failures. Authentication denied.",
        MAX_SYNC_ATTEMPTS,
        lastLockingFailure);
    String message = "Failed to resolve user authorities after " + MAX_SYNC_ATTEMPTS + " attempts";
    throw lastLockingFailure == null
        ? new AuthenticationServiceException(message)
        : new AuthenticationServiceException(message, lastLockingFailure);
  }

  /**
   * Whether the token attests a second factor: its {@value #AUTHENTICATION_METHODS_CLAIM} claim
   * lists {@value #SECOND_FACTOR_METHOD} (REQ-SEC-082).
   *
   * @param jwt the access token
   * @return {@code true} iff the claim is present and contains the one-time-password method
   */
  private static boolean attestsSecondFactor(@NonNull Jwt jwt) {
    List<String> methods = jwt.getClaimAsStringList(AUTHENTICATION_METHODS_CLAIM);
    return methods != null && methods.contains(SECOND_FACTOR_METHOD);
  }

  /**
   * Assembles a member's authorities from the database alone, with every stored role conferring;
   * the ingest gateway's acting-member path (ADR-0129), which reads no member token and whose
   * reduction never keeps the Admin role.
   *
   * @param user the member whose stored roles, approval status and memberships to read
   * @return the authorities, or the lone {@code ROLE_PENDING_APPROVAL} for a non-approved
   *     registration
   */
  public Collection<GrantedAuthority> assembleFor(@NonNull User user) {
    return assembleFor(user, true);
  }

  /**
   * Assembles a member's authorities from the database.
   *
   * <p>When {@code adminConfers} is {@code false} and the member holds the stored {@code ADMIN}
   * role, the authorities come from the other stored roles alone, so the {@code ADMIN} role and
   * every permission only it contributes are left out, and {@link
   * Roles#ADMIN_SECOND_FACTOR_REQUIRED_MARKER} is added; an admin holding nothing else carries the
   * marker alone rather than {@code ROLE_NO_ROLE}, so their views can offer the step-up sign-in.
   *
   * @param user the member whose stored roles, approval status and memberships to read
   * @param adminConfers whether the stored {@code ADMIN} role may confer its authorities
   * @return the authorities, or the lone {@code ROLE_PENDING_APPROVAL} for a non-approved
   *     registration
   */
  private Collection<GrantedAuthority> assembleFor(@NonNull User user, boolean adminConfers) {
    if (!user.isApproved()) {
      return List.of(PENDING_APPROVAL_AUTHORITY);
    }

    boolean adminWithheld =
        !adminConfers
            && user.getRoles().stream().anyMatch(CustomJwtGrantedAuthoritiesConverter::isAdmin);
    Collection<GrantedAuthority> authorities =
        user.getRoles().stream()
            .filter(role -> adminConfers || !isAdmin(role))
            .flatMap(role -> {
              Stream<GrantedAuthority> roleAuth =
                  Stream.of(
                      new SimpleGrantedAuthority(Roles.authority(MemberRoleCodes.codeOf(role))));
              Stream<GrantedAuthority> permAuth =
                  role.effectivePermissions().map(SimpleGrantedAuthority::new);
              return Stream.concat(roleAuth, permAuth);
            })
            .collect(Collectors.toCollection(ArrayList::new));

    addMembershipDerivedRoles(user, authorities);

    if (adminWithheld) {
      authorities.add(ADMIN_SECOND_FACTOR_REQUIRED_AUTHORITY);
      adminSecondFactorWithheld.increment();
    }

    if (authorities.isEmpty()) {
      return List.of(new SimpleGrantedAuthority(Roles.NO_ROLE_MARKER));
    }

    return List.copyOf(authorities);
  }

  /**
   * Whether a stored role is the {@code ADMIN} role, matched on its stable code.
   *
   * @param role the stored role
   * @return {@code true} iff the role's code is {@link Roles#ADMIN}
   */
  private static boolean isAdmin(@NonNull Role role) {
    return Roles.ADMIN.equals(MemberRoleCodes.codeOf(role));
  }

  /**
   * Appends the membership-derived authorities, but only while the member holds {@code KRT Member}:
   * without it no membership confers anything, the explicit flags included (ADR-0300, REQ-SEC-015).
   * Only memberships on active org units count; a deactivated unit confers nothing until it is
   * reactivated (REQ-ORG-032).
   *
   * <ul>
   *   <li>flat {@code ROLE_LOGISTICIAN} / {@code ROLE_MISSION_MANAGER} from the union of all
   *       memberships, conferred by a rank or an explicit flag;
   *   <li>a contextual {@code LOGISTICIAN} for each membership's own org unit where {@link
   *       OrgUnitMembership#isLogisticianOfOwnUnit()} holds, and a contextual {@code
   *       MISSION_MANAGER} per flag or own-unit officer rank;
   *   <li>contextual authorities for the org units a leadership membership reaches downward, via
   *       {@link OrgUnitCascadeService#cascadedOfficerReach(java.util.Collection)} (REQ-ORG-015).
   * </ul>
   *
   * @param user the local {@link User} record
   * @param authorities the authority list being assembled; appended in place
   */
  private void addMembershipDerivedRoles(
      @NonNull User user, @NonNull Collection<GrantedAuthority> authorities) {
    if (!authorities.contains(KRT_MEMBER_AUTHORITY)) {
      return;
    }
    List<OrgUnitMembership> memberships =
        orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(user.getId());
    if (memberships.isEmpty()) {
      return;
    }

    for (String code : MemberRoleCodes.derivedFromMemberships(memberships, true)) {
      authorities.add(new SimpleGrantedAuthority(Roles.authority(code)));
    }

    Set<GrantedAuthority> contextual = new LinkedHashSet<>();
    for (OrgUnitMembership m : memberships) {
      UUID orgUnitId = m.getId().getOrgUnitId();
      if (m.isLogisticianOfOwnUnit()) {
        contextual.add(new OrgUnitContextualAuthority("LOGISTICIAN", orgUnitId));
      }
      if (m.isMissionManager() || m.getRole().confersOwnUnitOfficerReach()) {
        contextual.add(new OrgUnitContextualAuthority("MISSION_MANAGER", orgUnitId));
      }
    }
    for (UUID cascadedOrgUnitId : orgUnitCascadeService.cascadedOfficerReach(memberships)) {
      contextual.add(new OrgUnitContextualAuthority("LOGISTICIAN", cascadedOrgUnitId));
      contextual.add(new OrgUnitContextualAuthority("MISSION_MANAGER", cascadedOrgUnitId));
    }
    authorities.addAll(contextual);
  }

  /**
   * The assembled authorities per cache key. Once an eviction has returned, nobody reads
   * authorities whose assembly began before it (REQ-SEC-088).
   */
  @RequiredArgsConstructor
  static final class MemberAuthoritiesCache {

    private final Object lock = new Object();

    private final Cache<String, Collection<GrantedAuthority>> entries;

    /** The number of evictions; raised under {@link #lock}, which a store holds as well. */
    private final AtomicLong evictions = new AtomicLong();

    /**
     * Looks up the authorities of one key.
     *
     * @param key the cache key
     * @return the stored authorities, or {@code null} when none are stored
     */
    @Nullable
    Collection<GrantedAuthority> find(@NonNull String key) {
      return entries.getIfPresent(key);
    }

    /**
     * Counts the evictions so far; ask before the authorities are assembled.
     *
     * @return the count to hand to {@link #storeUnlessEvictedSince}
     */
    long evictions() {
      return evictions.get();
    }

    /**
     * Stores assembled authorities, unless an eviction has made them doubtful.
     *
     * @param evictionsBefore the count of {@link #evictions()} from before the assembly
     * @param key the cache key
     * @param authorities the assembled authorities
     */
    void storeUnlessEvictedSince(
        long evictionsBefore,
        @NonNull String key,
        @NonNull Collection<GrantedAuthority> authorities) {
      synchronized (lock) {
        if (evictions.get() == evictionsBefore) {
          entries.put(key, authorities);
        }
      }
    }

    /**
     * Removes every entry of one member and keeps each assembly under way from storing its result.
     *
     * @param userId the member whose entries go
     */
    void evict(@NonNull UUID userId) {
      synchronized (lock) {
        evictions.incrementAndGet();
      }
      String prefix = keyPrefix(userId.toString());
      entries.asMap().keySet().removeIf(key -> key.startsWith(prefix));
    }
  }
}
