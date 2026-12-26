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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.exchange.api.IngestGatewayProperties;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientDirectory;
import de.greluc.krt.profit.basetool.backend.exchange.internal.KnownExchangeClients;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.DisabledAccountException;
import de.greluc.krt.profit.basetool.backend.identity.api.ErasedAccountException;
import de.greluc.krt.profit.basetool.backend.identity.api.Role;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserReconciliationService;
import de.greluc.krt.profit.basetool.backend.identity.api.events.AccountErasedEvent;
import de.greluc.krt.profit.basetool.backend.identity.api.events.MemberDepartedEvent;
import de.greluc.krt.profit.basetool.backend.identity.api.events.UserRolesChangedEvent;
import de.greluc.krt.profit.basetool.backend.kernel.OrgUnitKind;
import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.MembershipRole;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitCascadeService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthoritiesCacheProperties;
import de.greluc.krt.profit.basetool.backend.platform.api.ClientDirectory;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.support.SecondFactorClaims;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Unit tests for {@link CustomJwtGrantedAuthoritiesConverter}'s leadership cascade (REQ-ORG-015):
 * Bereichsleitung and OL memberships mint officer-equivalent flat and downward contextual
 * authorities; and for the second-factor rule of the Admin role (REQ-SEC-082).
 */
@ExtendWith(MockitoExtension.class)
class CustomJwtGrantedAuthoritiesConverterTest {

  @Mock private UserReconciliationService userReconciliationService;
  @Mock private OrgUnitMembershipRepository orgUnitMembershipRepository;
  @Mock private OrgUnitCascadeService orgUnitCascadeService;
  @Mock private Jwt jwt;

  /** The gateway allowlist a test may extend; the properties record reads it by reference. */
  private final List<String> gatewayClientIds = new ArrayList<>();

  /**
   * A real, spied instance with an empty gateway allowlist by default, so the machine-identity
   * carve-out only fires where a test sets one (ADR-0129).
   */
  @Spy
  private ClientDirectory clientDirectory =
      new ExchangeClientDirectory(
          new IngestGatewayProperties(gatewayClientIds), Mockito.mock(KnownExchangeClients.class));

  /**
   * A real instance, not a mock: the converter reads {@link AuthoritiesCacheProperties#ttl()} in
   * its constructor to size the memoisation window, so a mock would hand it {@code null} and the
   * Caffeine builder would fail before any test ran. The default five minutes (ADR-0174) is the
   * production value, so every case below exercises the shipped configuration.
   */
  @Spy
  private AuthoritiesCacheProperties authoritiesCacheProperties =
      BoundProperties.defaults(AuthoritiesCacheProperties.class);

  /**
   * A real registry, not a mock: the converter binds its cache meters in the constructor, and the
   * hit / miss counts are asserted below.
   */
  @Spy private MeterRegistry meterRegistry = new SimpleMeterRegistry();

  @InjectMocks private CustomJwtGrantedAuthoritiesConverter converter;

  private static final UUID USER_ID = UUID.randomUUID();
  private static final UUID BEREICH_ID = UUID.randomUUID();
  private static final UUID DESCENDANT_STAFFEL_ID = UUID.randomUUID();
  private static final UUID DESCENDANT_SK_ID = UUID.randomUUID();

  /**
   * A configured gateway gets only {@code ROLE_INGEST_GATEWAY} and is never registered as a user.
   */
  @Test
  void grantsAConfiguredGatewayTheMachineAuthorityAndNeverRegistersIt() {
    gatewayClientIds.add("test-ingest-gateway");
    when(jwt.getClaimAsString("azp")).thenReturn("test-ingest-gateway");

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertEquals(
        List.of(CustomJwtGrantedAuthoritiesConverter.GATEWAY_AUTHORITY),
        authorities.stream().map(GrantedAuthority::getAuthority).toList());
    verifyNoInteractions(userReconciliationService);
  }

  /**
   * A caller whose {@code azp} is not on the allowlist takes the ordinary member path.
   *
   * <p>The complement of the case above: without it, a carve-out that matched everything would
   * still pass, and every member would authenticate as a machine with no roles at all.
   */
  @Test
  void leavesANonGatewayCallerOnTheOrdinaryMemberPath() {
    gatewayClientIds.add("test-ingest-gateway");
    when(jwt.getClaimAsString("azp")).thenReturn("basetool-frontend");
    when(userReconciliationService.syncUser(jwt)).thenReturn(userWithNoRoles());

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertFalse(
        authorities.stream()
            .map(GrantedAuthority::getAuthority)
            .anyMatch(CustomJwtGrantedAuthoritiesConverter.GATEWAY_AUTHORITY::equals));
    verify(userReconciliationService).syncUser(jwt);
  }

  /**
   * The request is authorised by the stored roles; a realm-role claim grants nothing (REQ-SEC-088).
   */
  @Test
  void authorisesWithTheStoredRolesAndIgnoresTheRealmRoleClaim() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    Collection<String> authorities =
        converter.convert(token("session-1", "basetool-frontend", 1_700_000_000L, "Admin")).stream()
            .map(GrantedAuthority::getAuthority)
            .toList();

    assertTrue(authorities.contains("ROLE_KRT_MEMBER"), "the stored role must authorise");
    assertFalse(authorities.contains("ROLE_ADMIN"), "the token's claim must not");
  }

  /**
   * The database-only overload keeps its contract, which the ingest gateway's acting-member path
   * depends on (ADR-0129): with no token in hand it must still assemble from the stored set, the
   * Admin role included and without the second-factor marker.
   */
  @Test
  void assembleForAUserAloneStillReadsTheStoredRoles() {
    User user = userWithNoRoles();
    user.setRoles(Set.of(codeRole(Roles.ADMIN)));

    Collection<String> authorities =
        converter.assembleFor(user).stream().map(GrantedAuthority::getAuthority).toList();

    assertTrue(authorities.contains("ROLE_ADMIN"));
    assertFalse(authorities.contains(Roles.ADMIN_SECOND_FACTOR_REQUIRED_MARKER));
  }

  @Test
  void assembledPermissionsComeOnlyFromTheClosedVocabulary() {
    User user = userWithNoRoles();
    Role role = codeRole(Roles.BANK_EMPLOYEE);
    role.setPermissions(Set.of(Permissions.HANGAR_READ, "UNRECOGNIZED_PERMISSION"));
    user.setRoles(Set.of(role));

    Collection<String> authorities =
        converter.assembleFor(user).stream().map(GrantedAuthority::getAuthority).toList();

    assertEquals(
        Set.of(Roles.authority(Roles.BANK_EMPLOYEE), Permissions.HANGAR_READ),
        Set.copyOf(authorities));
  }

  /**
   * A role with its code, which is all the authority mapping reads.
   *
   * @param code the role's stable code
   * @return the role, with no permissions attached
   */
  private static Role codeRole(String code) {
    Role role = new Role();
    role.setCode(code);
    role.setName(code);
    role.setPermissions(Set.of());
    return role;
  }

  private User userWithNoRoles() {
    User user = new User();
    user.setId(USER_ID);
    return user;
  }

  private User krtMember() {
    User user = userWithNoRoles();
    user.setRoles(Set.of(codeRole(Roles.KRT_MEMBER)));
    return user;
  }

  private static OrgUnitMembership membership(UUID orgUnitId, OrgUnitKind kind) {
    OrgUnitMembership m = new OrgUnitMembership();
    m.setId(new OrgUnitMembershipId(USER_ID, orgUnitId));
    m.setKind(kind);
    return m;
  }

  @Test
  void convert_sameToken_memoisesAuthorities_assemblesOnce() {
    when(jwt.getSubject()).thenReturn("sub-1");
    when(jwt.getIssuedAt()).thenReturn(Instant.ofEpochSecond(1_700_000_000L));
    when(userReconciliationService.syncUser(jwt)).thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    Collection<GrantedAuthority> first = converter.convert(jwt);
    Collection<GrantedAuthority> second = converter.convert(jwt);

    assertEquals(first, second, "the memoised result must equal the freshly assembled one");
    verify(userReconciliationService, times(1)).syncUser(jwt);
    verify(orgUnitMembershipRepository, times(1)).findAllOnActiveOrgUnitsByIdUserId(USER_ID);
  }

  @Test
  void convert_freshlyIssuedToken_missesCache_reassembles() {
    when(jwt.getSubject()).thenReturn("sub-1");
    when(jwt.getIssuedAt())
        .thenReturn(Instant.ofEpochSecond(1_700_000_000L), Instant.ofEpochSecond(1_700_000_300L));
    when(userReconciliationService.syncUser(jwt)).thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    converter.convert(jwt);
    converter.convert(jwt);

    verify(userReconciliationService, times(2)).syncUser(jwt);
  }

  @Test
  void convert_tokenWithoutIssuedAt_bypassesCache() {
    when(jwt.getSubject()).thenReturn("sub-1");
    when(userReconciliationService.syncUser(jwt)).thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    converter.convert(jwt);
    converter.convert(jwt);

    verify(userReconciliationService, times(2)).syncUser(jwt);
  }

  /**
   * BE-PERF-08: a refreshed access token of the same Keycloak session is a HIT. Before, {@code
   * issuedAt} in the key made every refresh — every five minutes — rerun the whole storm, so a TTL
   * longer than the token lifespan bought nothing.
   */
  @Test
  void convert_refreshedTokenOfTheSameSession_isServedFromTheCache() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    converter.convert(token("session-1", "basetool-frontend", 1_700_000_000L, "KRT Member"));
    converter.convert(token("session-1", "basetool-frontend", 1_700_000_300L, "KRT Member"));

    verify(userReconciliationService, times(1)).syncUser(any(Jwt.class));
  }

  /** A role change of the member evicts their cached authorities, so it applies at once. */
  @Test
  void convert_afterTheMembersRolesChanged_reassemblesFromTheStoredRoles() {
    User admin = userWithNoRoles();
    admin.setRoles(Set.of(codeRole(Roles.ADMIN), codeRole(Roles.KRT_MEMBER)));
    Jwt jwt = token("session-1", "basetool-frontend", 1_700_000_000L);
    when(userReconciliationService.syncUser(jwt)).thenReturn(admin, krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    Collection<String> before =
        converter.convert(jwt).stream().map(GrantedAuthority::getAuthority).toList();
    converter.onRolesChanged(new UserRolesChangedEvent(USER_ID));
    Collection<String> after =
        converter.convert(jwt).stream().map(GrantedAuthority::getAuthority).toList();

    assertTrue(before.contains("ROLE_ADMIN"));
    assertFalse(after.contains("ROLE_ADMIN"), "a withdrawn role must bite on the next request");
    verify(userReconciliationService, times(2)).syncUser(jwt);
  }

  /**
   * An assembly that read the roles before a role change committed does not cache its result, so
   * the eviction that ran while it was assembling is not undone for the cache's TTL.
   */
  @Test
  void convert_whenTheRolesChangeWhileAssembling_doesNotCacheTheStaleResult() {
    User admin = userWithNoRoles();
    admin.setRoles(Set.of(codeRole(Roles.ADMIN), codeRole(Roles.KRT_MEMBER)));
    Jwt jwt = token("session-1", "basetool-frontend", 1_700_000_000L);
    when(userReconciliationService.syncUser(jwt))
        .thenAnswer(_ -> {
          converter.onRolesChanged(new UserRolesChangedEvent(USER_ID));
          return admin;
        })
        .thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    converter.convert(jwt);
    Collection<String> after =
        converter.convert(jwt).stream().map(GrantedAuthority::getAuthority).toList();

    assertFalse(after.contains("ROLE_ADMIN"), "the withdrawn role must not be served from cache");
    verify(userReconciliationService, times(2)).syncUser(jwt);
  }

  /**
   * An assembly that read the account before its deletion committed does not cache its result, so a
   * still-valid token of the deleted account is refused on its next request (REQ-DATA-048).
   */
  @Test
  void convert_whenTheAccountIsErasedWhileAssembling_isRefusedOnTheNextRequest() {
    Jwt jwt = token("session-1", "basetool-frontend", 1_700_000_000L);
    when(userReconciliationService.syncUser(jwt))
        .thenAnswer(_ -> {
          converter.onAccountErased(new AccountErasedEvent(USER_ID));
          return krtMember();
        })
        .thenThrow(new ErasedAccountException());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    converter.convert(jwt);

    assertThrows(ErasedAccountException.class, () -> converter.convert(jwt));
  }

  /** Another member's role change leaves this member's cached authorities alone. */
  @Test
  void convert_afterAnotherMembersRolesChanged_staysServedFromTheCache() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());
    Jwt jwt = token("session-1", "basetool-frontend", 1_700_000_000L);

    converter.convert(jwt);
    converter.onRolesChanged(new UserRolesChangedEvent(UUID.randomUUID()));
    converter.convert(jwt);

    verify(userReconciliationService, times(1)).syncUser(any(Jwt.class));
  }

  /**
   * A departure evicts the cached authorities, so a still-valid token of an account the roster sync
   * just saw disabled reaches the reconciliation again and is refused (REQ-SEC-088).
   */
  @Test
  void convert_afterTheMemberDeparted_reachesTheReconciliationAgainAndIsRefused() {
    Jwt jwt = token("session-1", "basetool-frontend", 1_700_000_000L);
    when(userReconciliationService.syncUser(jwt))
        .thenReturn(krtMember())
        .thenThrow(new DisabledAccountException());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    converter.convert(jwt);
    converter.onMemberDeparted(
        new MemberDepartedEvent(USER_ID, MemberDepartedEvent.REASON_DISABLED));

    assertThrows(DisabledAccountException.class, () -> converter.convert(jwt));
    verify(userReconciliationService, times(2)).syncUser(jwt);
  }

  /** A refused disabled account caches nothing: each of its requests is refused afresh. */
  @Test
  void convert_disabledAccount_isRefusedOnEveryRequestAndNothingIsCached() {
    Jwt jwt = token("session-1", "basetool-frontend", 1_700_000_000L);
    when(userReconciliationService.syncUser(jwt)).thenThrow(new DisabledAccountException());

    assertThrows(DisabledAccountException.class, () -> converter.convert(jwt));
    assertThrows(DisabledAccountException.class, () -> converter.convert(jwt));

    verify(userReconciliationService, times(2)).syncUser(jwt);
  }

  /** A new login is a new Keycloak session and therefore a miss, whatever the claims say. */
  @Test
  void convert_newSession_misses() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    converter.convert(token("session-1", "basetool-frontend", 1_700_000_000L, "KRT Member"));
    converter.convert(token("session-2", "basetool-frontend", 1_700_000_000L, "KRT Member"));

    verify(userReconciliationService, times(2)).syncUser(any(Jwt.class));
  }

  /**
   * Two clients of the same person never share an entry, even inside one Keycloak session and with
   * otherwise identical claims, because the assembly reads {@code azp} for the gateway check.
   */
  @Test
  void convert_sameSessionDifferentAzp_neverShareAnEntry() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    converter.convert(token("session-1", "basetool-frontend", 1_700_000_000L, "KRT Member"));
    converter.convert(token("session-1", "another-client", 1_700_000_000L, "KRT Member"));

    verify(userReconciliationService, times(2)).syncUser(any(Jwt.class));
  }

  /**
   * The per-token claims stay out of the fingerprint (a new {@code jti} and {@code exp} on every
   * refresh would otherwise make every refresh a miss again), while every other claim is in it.
   */
  @Test
  void authoritiesCacheKey_ignoresPerTokenClaimsButNotTheRest() {
    Jwt first = token("session-1", "basetool-frontend", 1_700_000_000L, "KRT Member");
    Jwt refreshed =
        Jwt.withTokenValue("t2")
            .header("alg", "none")
            .claims(claims -> claims.putAll(first.getClaims()))
            .issuedAt(Instant.ofEpochSecond(1_700_000_300L))
            .expiresAt(Instant.ofEpochSecond(1_700_000_600L))
            .claim("jti", "another-token-id")
            .build();
    Jwt renamed =
        Jwt.withTokenValue("t3")
            .header("alg", "none")
            .claims(claims -> claims.putAll(first.getClaims()))
            .claim("preferred_username", "renamed")
            .build();

    assertEquals(
        CustomJwtGrantedAuthoritiesConverter.authoritiesCacheKey(first),
        CustomJwtGrantedAuthoritiesConverter.authoritiesCacheKey(refreshed));
    assertNotEquals(
        CustomJwtGrantedAuthoritiesConverter.authoritiesCacheKey(first),
        CustomJwtGrantedAuthoritiesConverter.authoritiesCacheKey(renamed));
  }

  /**
   * The memoisation is observable: a hit and a miss land on {@code cache_gets_total} under {@code
   * cache="jwt-authorities"}, the series the Spring-apps dashboard and {@code CacheHitRatioLow}
   * already read for every other cache.
   */
  @Test
  void convert_publishesHitsAndMissesUnderTheCacheMeters() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    converter.convert(token("session-1", "basetool-frontend", 1_700_000_000L, "KRT Member"));
    converter.convert(token("session-1", "basetool-frontend", 1_700_000_300L, "KRT Member"));

    assertEquals(1.0, cacheGets("hit"));
    assertEquals(1.0, cacheGets("miss"));
  }

  /**
   * Reads one {@code cache.gets} counter of the authorities cache.
   *
   * @param result {@code hit} or {@code miss}
   * @return the counter value
   */
  private double cacheGets(String result) {
    return meterRegistry
        .get("cache.gets")
        .tag("cache", CustomJwtGrantedAuthoritiesConverter.AUTHORITIES_CACHE_NAME)
        .tag("result", result)
        .functionCounter()
        .count();
  }

  /**
   * A real, Keycloak-shaped access token of a sign-in that passed the OTP step, for the session-key
   * tests.
   *
   * @param sid the Keycloak session id
   * @param azp the authorized party
   * @param issuedAtEpochSecond the token's {@code iat}
   * @param realmRoles the realm roles the token still carries, which grant nothing
   * @return the token, with {@code amr: ["otp"]}
   */
  private static Jwt token(String sid, String azp, long issuedAtEpochSecond, String... realmRoles) {
    return tokenBuilder(sid, azp, issuedAtEpochSecond, realmRoles)
        .claims(SecondFactorClaims::attest)
        .build();
  }

  /**
   * The same token as {@link #token}, of a sign-in that attests no second factor.
   *
   * @param sid the Keycloak session id
   * @param azp the authorized party
   * @param issuedAtEpochSecond the token's {@code iat}
   * @return the token, without an {@code amr} claim
   */
  private static Jwt tokenWithoutSecondFactor(String sid, String azp, long issuedAtEpochSecond) {
    return tokenBuilder(sid, azp, issuedAtEpochSecond).build();
  }

  /**
   * The builder behind {@link #token} and {@link #tokenWithoutSecondFactor}.
   *
   * @param sid the Keycloak session id
   * @param azp the authorized party
   * @param issuedAtEpochSecond the token's {@code iat}
   * @param realmRoles the realm roles the token still carries, which grant nothing
   * @return the builder, without an {@code amr} claim
   */
  private static Jwt.Builder tokenBuilder(
      String sid, String azp, long issuedAtEpochSecond, String... realmRoles) {
    return Jwt.withTokenValue("token-" + sid + '-' + azp + '-' + issuedAtEpochSecond)
        .header("alg", "none")
        .subject(USER_ID.toString())
        .claim("sid", sid)
        .claim("azp", azp)
        .claim("jti", "jti-" + issuedAtEpochSecond)
        .claim("preferred_username", "member")
        .claim("realm_access", Map.of("roles", List.of(realmRoles)))
        .issuedAt(Instant.ofEpochSecond(issuedAtEpochSecond))
        .expiresAt(Instant.ofEpochSecond(issuedAtEpochSecond + 300));
  }

  /**
   * A token whose {@code amr} lists {@code otp} carries the stored Admin role and its permissions
   * (REQ-SEC-082).
   */
  @Test
  void secondFactorToken_ofAnAdmin_carriesTheAdminRoleAndItsPermissions() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(adminOnly());

    Collection<String> authorities =
        converter.convert(token("session-1", "basetool-frontend", 1_700_000_000L)).stream()
            .map(GrantedAuthority::getAuthority)
            .toList();

    assertTrue(authorities.contains("ROLE_ADMIN"));
    assertTrue(authorities.contains(Permissions.USER_MANAGE));
    assertFalse(authorities.contains(Roles.ADMIN_SECOND_FACTOR_REQUIRED_MARKER));
    assertEquals(0.0, adminSecondFactorWithheld());
  }

  /**
   * Without the attestation the Admin role and every permission only it grants are withheld, a
   * permission another stored role grants stays, and the marker is added.
   */
  @Test
  void tokenWithoutSecondFactor_ofAnAdmin_withholdsTheAdminRoleAndItsOwnPermissions() {
    User admin = adminOnly();
    Role bankEmployee = codeRole(Roles.BANK_EMPLOYEE);
    bankEmployee.setPermissions(Set.of(Permissions.HANGAR_READ));
    admin.setRoles(Set.of(admin.getRoles().iterator().next(), bankEmployee));
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(admin);

    Collection<String> authorities =
        converter
            .convert(tokenWithoutSecondFactor("session-1", "basetool-frontend", 1_700_000_000L))
            .stream()
            .map(GrantedAuthority::getAuthority)
            .toList();

    assertFalse(authorities.contains("ROLE_ADMIN"), "the Admin role needs the second factor");
    assertFalse(authorities.contains(Permissions.USER_MANAGE), "a permission only Admin grants");
    assertTrue(authorities.contains(Permissions.HANGAR_READ), "another role grants it too");
    assertTrue(authorities.contains(Roles.authority(Roles.BANK_EMPLOYEE)));
    assertTrue(authorities.contains(Roles.ADMIN_SECOND_FACTOR_REQUIRED_MARKER));
  }

  /** An {@code amr} without {@code otp} attests no second factor. */
  @Test
  void passwordOnlyAmr_isNoSecondFactor() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(adminOnly());
    Jwt passwordOnly =
        tokenBuilder("session-1", "basetool-frontend", 1_700_000_000L)
            .claim(
                CustomJwtGrantedAuthoritiesConverter.AUTHENTICATION_METHODS_CLAIM, List.of("pwd"))
            .build();

    Collection<String> authorities =
        converter.convert(passwordOnly).stream().map(GrantedAuthority::getAuthority).toList();

    assertEquals(List.of(Roles.ADMIN_SECOND_FACTOR_REQUIRED_MARKER), authorities);
  }

  /**
   * An admin who is also a KRT Member keeps the membership-derived authorities without the
   * attestation, beside the marker.
   */
  @Test
  void tokenWithoutSecondFactor_ofAnAdminWhoIsKrtMember_keepsTheMembershipAuthorities() {
    User admin = krtMember();
    admin.setRoles(Set.of(codeRole(Roles.ADMIN), codeRole(Roles.KRT_MEMBER)));
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(admin);
    UUID squadronId = UUID.randomUUID();
    OrgUnitMembership lead = membership(squadronId, OrgUnitKind.SQUADRON);
    lead.setRole(MembershipRole.STAFFELLEITER);
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of(lead));
    when(orgUnitCascadeService.cascadedOfficerReach(any())).thenReturn(Set.of());

    Jwt withoutFactor = tokenWithoutSecondFactor("session-1", "basetool-frontend", 1_700_000_000L);

    Collection<GrantedAuthority> authorities = converter.convert(withoutFactor);

    assertFalse(authorities.contains(new SimpleGrantedAuthority("ROLE_ADMIN")));
    assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")));
    assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_LOGISTICIAN")));
    assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_MISSION_MANAGER")));
    assertTrue(authorities.contains(new OrgUnitContextualAuthority("LOGISTICIAN", squadronId)));
    assertTrue(
        authorities.contains(
            new SimpleGrantedAuthority(Roles.ADMIN_SECOND_FACTOR_REQUIRED_MARKER)));
  }

  /**
   * An admin holding no other role carries the marker alone without the attestation, never the
   * no-role marker that would route them away from the step-up.
   */
  @Test
  void tokenWithoutSecondFactor_ofAnAdminOnly_carriesTheMarkerAloneNotNoRole() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(adminOnly());

    Jwt withoutFactor = tokenWithoutSecondFactor("session-1", "basetool-frontend", 1_700_000_000L);

    Collection<GrantedAuthority> authorities = converter.convert(withoutFactor);

    assertEquals(
        List.of(new SimpleGrantedAuthority(Roles.ADMIN_SECOND_FACTOR_REQUIRED_MARKER)),
        List.copyOf(authorities));
    assertEquals(1.0, adminSecondFactorWithheld(), "the withheld assembly is counted");
  }

  /**
   * Reads the {@code basetool_admin_second_factor_withheld_total} counter.
   *
   * @return the counter value
   */
  private double adminSecondFactorWithheld() {
    return meterRegistry.get(ScopeMetricNames.ADMIN_SECOND_FACTOR_WITHHELD).counter().count();
  }

  /** A member without the Admin role carries no marker, whatever the token attests. */
  @Test
  void tokenWithoutSecondFactor_ofANonAdmin_carriesNoMarker() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    Collection<String> authorities =
        converter
            .convert(tokenWithoutSecondFactor("session-1", "basetool-frontend", 1_700_000_000L))
            .stream()
            .map(GrantedAuthority::getAuthority)
            .toList();

    assertEquals(List.of(Roles.authority(Roles.KRT_MEMBER)), authorities);
  }

  /**
   * A catalogue curator carries the role and {@code CATALOGUE_CORRECT} whatever the token attests,
   * and no step-up marker: the permission needs no second factor (REQ-SEC-095).
   */
  @Test
  void tokenWithoutSecondFactor_ofACurator_carriesTheCataloguePermissionAndNoMarker() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(curatorOnly());

    Collection<String> authorities =
        converter
            .convert(tokenWithoutSecondFactor("session-1", "basetool-frontend", 1_700_000_000L))
            .stream()
            .map(GrantedAuthority::getAuthority)
            .toList();

    assertEquals(
        Set.of(Roles.authority(Roles.CATALOGUE_CURATOR), Permissions.CATALOGUE_CORRECT),
        Set.copyOf(authorities));
  }

  /**
   * An admin without the attestation loses {@code CATALOGUE_CORRECT} with the Admin role, since
   * only that role grants it to them (REQ-SEC-082, REQ-SEC-095).
   */
  @Test
  void tokenWithoutSecondFactor_ofAnAdmin_withholdsTheCataloguePermissionTheAdminRoleGrants() {
    User admin = adminOnly();
    admin.getRoles().iterator().next().setPermissions(Set.of(Permissions.CATALOGUE_CORRECT));
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(admin);

    Collection<String> authorities =
        converter
            .convert(tokenWithoutSecondFactor("session-1", "basetool-frontend", 1_700_000_000L))
            .stream()
            .map(GrantedAuthority::getAuthority)
            .toList();

    assertEquals(List.of(Roles.ADMIN_SECOND_FACTOR_REQUIRED_MARKER), authorities);
  }

  /**
   * The step-up token of a session never meets the cached answer of the same session's token
   * without the factor, and the reverse: the claims fingerprint covers {@code amr}.
   */
  @Test
  void convert_tokensWithAndWithoutTheSecondFactor_areSeparateCacheEntries() {
    when(userReconciliationService.syncUser(any(Jwt.class))).thenReturn(adminOnly());
    Jwt withoutFactor = tokenWithoutSecondFactor("session-1", "basetool-frontend", 1_700_000_000L);
    Jwt stepUp = token("session-1", "basetool-frontend", 1_700_000_300L);

    Collection<String> before =
        converter.convert(withoutFactor).stream().map(GrantedAuthority::getAuthority).toList();
    Collection<String> after =
        converter.convert(stepUp).stream().map(GrantedAuthority::getAuthority).toList();
    Collection<String> again =
        converter.convert(withoutFactor).stream().map(GrantedAuthority::getAuthority).toList();

    assertNotEquals(
        CustomJwtGrantedAuthoritiesConverter.authoritiesCacheKey(withoutFactor),
        CustomJwtGrantedAuthoritiesConverter.authoritiesCacheKey(stepUp));
    assertFalse(before.contains("ROLE_ADMIN"));
    assertTrue(after.contains("ROLE_ADMIN"), "the step-up token is assembled, not served");
    assertFalse(again.contains("ROLE_ADMIN"), "the factor-less entry keeps its own answer");
    verify(userReconciliationService, times(2)).syncUser(any(Jwt.class));
  }

  /**
   * An approved member holding only the Admin role, whose role grants {@link
   * Permissions#USER_MANAGE} and {@link Permissions#HANGAR_READ}.
   *
   * @return the member
   */
  private User adminOnly() {
    User user = userWithNoRoles();
    Role admin = codeRole(Roles.ADMIN);
    admin.setPermissions(Set.of(Permissions.USER_MANAGE, Permissions.HANGAR_READ));
    user.setRoles(Set.of(admin));
    return user;
  }

  private User curatorOnly() {
    User user = userWithNoRoles();
    Role curator = codeRole(Roles.CATALOGUE_CURATOR);
    curator.setPermissions(Set.of(Permissions.CATALOGUE_CORRECT));
    user.setRoles(Set.of(curator));
    return user;
  }

  @Test
  void plainStaffelMember_getsNoLeadershipRolesAndNoCascade() {
    when(userReconciliationService.syncUser(jwt)).thenReturn(krtMember());
    OrgUnitMembership plain = membership(DESCENDANT_STAFFEL_ID, OrgUnitKind.SQUADRON);
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of(plain));
    when(orgUnitCascadeService.cascadedOfficerReach(any())).thenReturn(Set.of());

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertFalse(authorities.contains(new SimpleGrantedAuthority("ROLE_LOGISTICIAN")));
    assertFalse(authorities.contains(new SimpleGrantedAuthority("ROLE_MISSION_MANAGER")));
    assertFalse(
        authorities.contains(new OrgUnitContextualAuthority("LOGISTICIAN", DESCENDANT_STAFFEL_ID)));
  }

  @Test
  void flagOnlyBereichLogistician_isMintedForTheBereichAloneAndTheCascadeIsLeftToTheScopeLayer() {
    when(userReconciliationService.syncUser(jwt)).thenReturn(krtMember());
    OrgUnitMembership flagged = membership(BEREICH_ID, OrgUnitKind.BEREICH);
    flagged.setLogistician(true);
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of(flagged));
    when(orgUnitCascadeService.cascadedOfficerReach(any())).thenReturn(Set.of());

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertTrue(authorities.contains(new OrgUnitContextualAuthority("LOGISTICIAN", BEREICH_ID)));
    assertFalse(
        authorities.contains(new OrgUnitContextualAuthority("LOGISTICIAN", DESCENDANT_STAFFEL_ID)));
  }

  @Test
  void bereichsleiter_getsFlatRolesAndCascadedContextualAuthorities() {
    when(userReconciliationService.syncUser(jwt)).thenReturn(krtMember());
    OrgUnitMembership lead = membership(BEREICH_ID, OrgUnitKind.BEREICH);
    lead.setRole(MembershipRole.BEREICHSLEITER);
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of(lead));
    when(orgUnitCascadeService.cascadedOfficerReach(any()))
        .thenReturn(Set.of(BEREICH_ID, DESCENDANT_STAFFEL_ID, DESCENDANT_SK_ID));

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_LOGISTICIAN")));
    assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_MISSION_MANAGER")));
    for (UUID reached : List.of(BEREICH_ID, DESCENDANT_STAFFEL_ID, DESCENDANT_SK_ID)) {
      assertTrue(authorities.contains(new OrgUnitContextualAuthority("LOGISTICIAN", reached)));
      assertTrue(authorities.contains(new OrgUnitContextualAuthority("MISSION_MANAGER", reached)));
    }
  }

  @Test
  void bereichsleiter_ownUnitAndCascadeYieldEachContextualAuthorityOnce() {
    when(userReconciliationService.syncUser(jwt)).thenReturn(krtMember());
    OrgUnitMembership lead = membership(BEREICH_ID, OrgUnitKind.BEREICH);
    lead.setRole(MembershipRole.BEREICHSLEITER);
    lead.setLogistician(true);
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of(lead));
    when(orgUnitCascadeService.cascadedOfficerReach(any()))
        .thenReturn(Set.of(BEREICH_ID, DESCENDANT_STAFFEL_ID));

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    for (UUID reached : List.of(BEREICH_ID, DESCENDANT_STAFFEL_ID)) {
      assertEquals(
          1,
          Collections.frequency(
              authorities, new OrgUnitContextualAuthority("LOGISTICIAN", reached)));
      assertEquals(
          1,
          Collections.frequency(
              authorities, new OrgUnitContextualAuthority("MISSION_MANAGER", reached)));
    }
  }

  @Test
  void olMember_getsFlatRolesAndContextualAuthoritiesForEveryReachedUnit() {
    when(userReconciliationService.syncUser(jwt)).thenReturn(krtMember());
    UUID olId = UUID.randomUUID();
    OrgUnitMembership ol = membership(olId, OrgUnitKind.ORGANISATIONSLEITUNG);
    ol.setRole(MembershipRole.OL_MEMBER);
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of(ol));
    when(orgUnitCascadeService.cascadedOfficerReach(any()))
        .thenReturn(Set.of(olId, BEREICH_ID, DESCENDANT_STAFFEL_ID));

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_LOGISTICIAN")));
    assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_MISSION_MANAGER")));
    assertTrue(
        authorities.contains(new OrgUnitContextualAuthority("LOGISTICIAN", DESCENDANT_STAFFEL_ID)));
  }

  @Test
  void staffelleiter_getsFlatRolesAndOwnSquadronContextualOnly_noCascade() {
    when(userReconciliationService.syncUser(jwt)).thenReturn(krtMember());
    UUID squadronId = UUID.randomUUID();
    OrgUnitMembership lead = membership(squadronId, OrgUnitKind.SQUADRON);
    lead.setRole(MembershipRole.STAFFELLEITER);
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of(lead));
    when(orgUnitCascadeService.cascadedOfficerReach(any())).thenReturn(Set.of());

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_LOGISTICIAN")));
    assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_MISSION_MANAGER")));
    assertTrue(authorities.contains(new OrgUnitContextualAuthority("LOGISTICIAN", squadronId)));
    assertTrue(authorities.contains(new OrgUnitContextualAuthority("MISSION_MANAGER", squadronId)));
    UUID foreignUnit = UUID.randomUUID();
    assertFalse(authorities.contains(new OrgUnitContextualAuthority("LOGISTICIAN", foreignUnit)));
    assertFalse(
        authorities.contains(new OrgUnitContextualAuthority("MISSION_MANAGER", foreignUnit)));
  }

  @Test
  void aRetainedSeatWithoutKrtMember_mintsNoRankDerivedAuthorityAndNoCascade() {
    when(userReconciliationService.syncUser(jwt)).thenReturn(userWithNoRoles());
    OrgUnitMembership lead = membership(BEREICH_ID, OrgUnitKind.BEREICH);
    lead.setRole(MembershipRole.BEREICHSLEITER);
    OrgUnitMembership staffelleiter = membership(DESCENDANT_STAFFEL_ID, OrgUnitKind.SQUADRON);
    staffelleiter.setRole(MembershipRole.STAFFELLEITER);
    lenient()
        .when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of(lead, staffelleiter));

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertNoMembershipDerivedAuthority(authorities);
    verifyNoInteractions(orgUnitCascadeService);
  }

  @Test
  void explicitFlagsWithoutKrtMember_mintNothingEither() {
    when(userReconciliationService.syncUser(jwt)).thenReturn(userWithNoRoles());
    OrgUnitMembership logistician = membership(BEREICH_ID, OrgUnitKind.BEREICH);
    logistician.setLogistician(true);
    OrgUnitMembership missionManager = membership(DESCENDANT_STAFFEL_ID, OrgUnitKind.SQUADRON);
    missionManager.setMissionManager(true);
    lenient()
        .when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of(logistician, missionManager));

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertNoMembershipDerivedAuthority(authorities);
  }

  /**
   * Asserts that no membership confers a flat or contextual Logistician or Mission Manager
   * authority (REQ-SEC-015).
   */
  private static void assertNoMembershipDerivedAuthority(Collection<GrantedAuthority> authorities) {
    assertFalse(authorities.contains(new SimpleGrantedAuthority("ROLE_LOGISTICIAN")));
    assertFalse(authorities.contains(new SimpleGrantedAuthority("ROLE_MISSION_MANAGER")));
    assertTrue(
        authorities.stream().noneMatch(OrgUnitContextualAuthority.class::isInstance),
        "no contextual authority comes from a membership without KRT Member");
  }

  @Test
  void pendingRegistration_getsOnlyPendingApprovalAndNeverConsultsMembership() {
    User pending = userWithNoRoles();
    pending.setApprovalStatus(ApprovalStatus.PENDING);
    when(userReconciliationService.syncUser(jwt)).thenReturn(pending);

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertEquals(
        List.of(new SimpleGrantedAuthority("ROLE_PENDING_APPROVAL")), List.copyOf(authorities));
    assertFalse(authorities.contains(new SimpleGrantedAuthority("ROLE_GUEST")));
    assertFalse(authorities.contains(new SimpleGrantedAuthority(Roles.NO_ROLE_MARKER)));
    verifyNoInteractions(orgUnitMembershipRepository, orgUnitCascadeService);
  }

  @Test
  void rejectedRegistration_getsOnlyPendingApprovalAuthority() {
    User rejected = userWithNoRoles();
    rejected.setApprovalStatus(ApprovalStatus.REJECTED);
    when(userReconciliationService.syncUser(jwt)).thenReturn(rejected);

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertEquals(
        List.of(new SimpleGrantedAuthority("ROLE_PENDING_APPROVAL")), List.copyOf(authorities));
    verifyNoInteractions(orgUnitMembershipRepository, orgUnitCascadeService);
  }

  /**
   * A pending verdict is not memoised, so an approval applies on the next request of the same
   * Keycloak session instead of after the cache TTL (REQ-SEC-056).
   */
  @Test
  void convert_pendingVerdict_isNotMemoised_approvalAppliesOnTheNextRequest() {
    when(jwt.getSubject()).thenReturn("sub-1");
    when(jwt.getClaimAsString("sid")).thenReturn("keycloak-session-1");
    User pending = userWithNoRoles();
    pending.setApprovalStatus(ApprovalStatus.PENDING);
    User approved = krtMember();
    when(userReconciliationService.syncUser(jwt)).thenReturn(pending, approved);
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    Collection<GrantedAuthority> beforeApproval = converter.convert(jwt);
    Collection<GrantedAuthority> afterApproval = converter.convert(jwt);
    Collection<GrantedAuthority> memoised = converter.convert(jwt);

    assertEquals(
        List.of(new SimpleGrantedAuthority(Roles.PENDING_APPROVAL_MARKER)),
        List.copyOf(beforeApproval));
    assertTrue(afterApproval.contains(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")));
    assertEquals(afterApproval, memoised, "the approved verdict is memoised as before");
    verify(userReconciliationService, times(2)).syncUser(jwt);
  }

  @Test
  void memberlessUser_getsNoMembershipDerivedAuthorities() {
    when(userReconciliationService.syncUser(jwt)).thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());
    lenient().when(orgUnitCascadeService.cascadedOfficerReach(any())).thenReturn(Set.of());

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertFalse(authorities.contains(new SimpleGrantedAuthority("ROLE_LOGISTICIAN")));
    assertFalse(authorities.contains(new SimpleGrantedAuthority("ROLE_MISSION_MANAGER")));
  }

  @Test
  void convert_retriesOnOptimisticLockThenSucceeds() {
    when(userReconciliationService.syncUser(jwt))
        .thenThrow(new ObjectOptimisticLockingFailureException(User.class, USER_ID))
        .thenReturn(krtMember());
    when(orgUnitMembershipRepository.findAllOnActiveOrgUnitsByIdUserId(USER_ID))
        .thenReturn(List.of());

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertNotNull(authorities, "the retried sync must resolve to a real authority collection");
    verify(userReconciliationService, times(2)).syncUser(jwt);
  }

  @Test
  void convert_exhaustsRetries_throwsAuthenticationServiceException() {
    when(userReconciliationService.syncUser(jwt))
        .thenThrow(new ObjectOptimisticLockingFailureException(User.class, USER_ID));

    assertThrows(AuthenticationServiceException.class, () -> converter.convert(jwt));
    verify(userReconciliationService, times(3)).syncUser(jwt);
  }
}
