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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogKind;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.SubjectAuthentication;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * The backend's own check of an exchange request, used as {@code @exchangeGate} in {@code
 * PreAuthorize} on every exchange controller method (REQ-XCH-004): the caller is an acting member
 * relayed for a registry client, the global switch is on, the bank switch is on for a request of
 * the bank route family (REQ-BXCH-006, {@link BankExchangeRoutes}), the job-order family switch is
 * on for a request of the job-order route family and the job-order writes switch for its writes
 * (REQ-OXCH-009, {@link JobOrderExchangeRoutes}), the client is active, the member has not
 * disconnected the installation or, after the connection was made, the client (REQ-XCH-008), and
 * the needed capability was both relayed and granted in the registry (for {@code catalog/resolve}
 * and {@code catalog/locations}, until the catalogue scope transition ends, any usable capability,
 * REQ-CATX-028). A request of the trade-route family also needs the route tool switched on and the
 * member to hold its gate (REQ-TXCH-001, {@link TradeRouteExchangeAccess}). Every refusal is
 * counted; a relayed request is refused with the code and status the gateway's own gate answers for
 * the same situation (REQ-XCH-025), so a client sees one code whichever side refuses it.
 */
@Slf4j
@Component("exchangeGate")
public class ExchangeGate {

  /** Refusal reason: the caller is not an acting member relayed for an external client. */
  static final String REASON_NOT_RELAYED = "not_relayed";

  /** Refusal reason: the global exchange switch is off. */
  static final String REASON_SWITCH_OFF = "switch_off";

  /** Refusal reason: the bank switch is off and the request is for the bank route family. */
  static final String REASON_BANK_SWITCH_OFF = "bank_switch_off";

  /**
   * Refusal reason: the job-order family switch is off and the request is for the job-order route
   * family.
   */
  static final String REASON_JOB_ORDER_SWITCH_OFF = "job_order_switch_off";

  /** Refusal reason: the job-order writes switch is off and the request is a job-order write. */
  static final String REASON_JOB_ORDER_WRITES_SWITCH_OFF = "job_order_writes_switch_off";

  /** Refusal reason: the route tool is off and the request is for the trade-route family. */
  static final String REASON_TRADE_ROUTE_SWITCH_OFF = "trade_route_switch_off";

  /** Refusal reason: the member of a trade-route request does not hold the route tool's gate. */
  static final String REASON_TRADE_ROUTE_NOT_PERMITTED = "trade_route_not_permitted";

  /**
   * Refusal reason: the content of an admitted request needs a further capability the client does
   * not hold.
   */
  static final String REASON_FURTHER_SCOPE_MISSING = "further_scope_missing";

  /** Refusal reason: the relayed client is not in the registry. */
  static final String REASON_CLIENT_UNKNOWN = "client_unknown";

  /** Refusal reason: the relayed client is suspended. */
  static final String REASON_CLIENT_SUSPENDED = "client_suspended";

  /** Refusal reason: the needed capability was not relayed or not granted to the client. */
  static final String REASON_SCOPE_MISSING = "scope_missing";

  /** Refusal reason: the member disconnected the calling installation. */
  static final String REASON_INSTALLATION_REVOKED = "installation_revoked";

  /** Refusal reason: the member disconnected the client after the relayed connection was made. */
  static final String REASON_CLIENT_REVOKED = "client_revoked";

  /** Refusal reason: the mirrored client revocations could not be read, so none is assumed. */
  static final String REASON_REVOCATIONS_UNREADABLE = "revocations_unreadable";

  private final ExchangeClientRepository clientRepository;
  private final ExchangeSettingsRepository settingsRepository;
  private final ExchangeInstallationRepository installationRepository;
  private final ExchangeClientRevocationRepository clientRevocationRepository;
  private final ExchangeRevocationMirror revocationMirror;
  private final MeterRegistry meterRegistry;

  /** Tells whether the catalogue scope transition still runs (REQ-CATX-028). */
  private final ExchangeScopeTransition scopeTransition;

  /** Checks what a trade-route request needs beside the exchange's own conditions. */
  private final TradeRouteExchangeAccess tradeRouteAccess;

  /** How each switch refuses a request it stops, iterated in the switches' declaration order. */
  private final EnumMap<ExchangeSwitch, ExchangeSwitchRefusal> switchRefusals;

  /**
   * Creates the gate.
   *
   * @param clientRepository reads the registry client and its grants
   * @param settingsRepository reads the switches
   * @param installationRepository reads the member's installation revocations
   * @param clientRevocationRepository reads the member's stored client revocations
   * @param revocationMirror reads the client revocations the gateway reads
   * @param meterRegistry holds the gate's refusal counter
   * @param bankMetrics counts a bank route refused while the bank switch is off
   * @param jobOrderMetrics counts a job-order route refused while a job-order switch is off
   * @param scopeTransition tells whether the catalogue scope transition still runs
   * @param tradeRouteAccess checks the route tool's switch and gate for a trade-route request
   */
  public ExchangeGate(
      ExchangeClientRepository clientRepository,
      ExchangeSettingsRepository settingsRepository,
      ExchangeInstallationRepository installationRepository,
      ExchangeClientRevocationRepository clientRevocationRepository,
      ExchangeRevocationMirror revocationMirror,
      MeterRegistry meterRegistry,
      ExchangeBankMetrics bankMetrics,
      ExchangeJobOrderMetrics jobOrderMetrics,
      ExchangeScopeTransition scopeTransition,
      TradeRouteExchangeAccess tradeRouteAccess) {
    this.clientRepository = clientRepository;
    this.settingsRepository = settingsRepository;
    this.installationRepository = installationRepository;
    this.clientRevocationRepository = clientRevocationRepository;
    this.revocationMirror = revocationMirror;
    this.meterRegistry = meterRegistry;
    this.scopeTransition = scopeTransition;
    this.tradeRouteAccess = tradeRouteAccess;
    this.switchRefusals = ExchangeSwitchRefusal.byArea(bankMetrics, jobOrderMetrics);
  }

  /** Registers the refusal counter for every reason at zero, so a first refusal is an increase. */
  @PostConstruct
  void registerRefusalCounters() {
    Stream.concat(
            Stream.of(
                REASON_NOT_RELAYED,
                REASON_TRADE_ROUTE_SWITCH_OFF,
                REASON_TRADE_ROUTE_NOT_PERMITTED,
                REASON_FURTHER_SCOPE_MISSING,
                REASON_CLIENT_UNKNOWN,
                REASON_CLIENT_SUSPENDED,
                REASON_SCOPE_MISSING,
                REASON_INSTALLATION_REVOKED,
                REASON_CLIENT_REVOKED,
                REASON_REVOCATIONS_UNREADABLE),
            switchRefusals.values().stream().map(ExchangeSwitchRefusal::reason))
        .forEach(reason ->
            meterRegistry.counter(
                ExchangeMetricNames.EXCHANGE_GATE_REFUSED, MetricNames.TAG_REASON, reason));
  }

  /**
   * Allows a request that needs one capability.
   *
   * @param scope the capability's OAuth scope
   * @param authentication the current authentication
   * @return {@code true} when every condition holds, {@code false} when the caller is not a relayed
   *     acting member or, on a trade-route request, a member without the route tool's gate
   * @throws ExchangeProblemException with the gateway's code for a relayed request the registry,
   *     the revocations or the grants refuse
   */
  @Transactional(readOnly = true)
  public boolean allows(@NotNull String scope, @Nullable Authentication authentication) {
    return allowsAnyOf(Set.of(scope), authentication);
  }

  /**
   * Allows a request that one of two capabilities admits; the service then answers by the one held.
   *
   * @param scope one capability's scope
   * @param otherScope the other capability's scope
   * @param authentication the caller, or {@code null}
   * @return {@code false} when the caller is no relayed acting member
   * @throws ExchangeProblemException with the gateway's code when the switches, the client, the
   *     revocations or the grants refuse
   */
  @Transactional(readOnly = true)
  public boolean allowsEither(
      @NotNull String scope, @NotNull String otherScope, @Nullable Authentication authentication) {
    return allowsAnyOf(Set.of(scope, otherScope), authentication);
  }

  private boolean allowsAnyOf(
      @NotNull Set<String> scopes, @Nullable Authentication authentication) {
    Optional<Set<String>> usable = usableScopes(authentication);
    if (usable.isEmpty()) {
      return false;
    }
    if (Collections.disjoint(usable.get(), scopes)) {
      throw refuse(REASON_SCOPE_MISSING, ExchangeProblemException.scopeMissing());
    }
    return admitsTradeRoute(Objects.requireNonNull(authentication));
  }

  /**
   * Checks what a trade-route request needs beside its scope; any other request passes.
   *
   * @param authentication the relayed authentication
   * @return {@code false} when the member does not hold the route tool's gate
   * @throws ExchangeProblemException {@code 404 TRADE_ROUTES_DISABLED} while the tool is off
   */
  private boolean admitsTradeRoute(@NotNull Authentication authentication) {
    HttpServletRequest request = currentRequest();
    Optional<TradeRouteExchangeAccess.Denial> denial =
        tradeRouteAccess.denialOf(
            request == null ? null : request.getRequestURI(),
            UUID.fromString(((SubjectAuthentication) authentication).subject()));
    if (denial.isEmpty()) {
      return true;
    }
    return switch (denial.get()) {
      case TOOL_SWITCHED_OFF ->
          throw refuse(
              REASON_TRADE_ROUTE_SWITCH_OFF, ExchangeProblemException.tradeRoutesDisabled());
      case NOT_A_MEMBER -> {
        count(REASON_TRADE_ROUTE_NOT_PERMITTED);
        yield false;
      }
    };
  }

  /**
   * Allows a request of the catalogue scope transition (REQ-CATX-028): it needs the catalogue
   * domain's read scope, or, until the transition ends, any usable capability.
   *
   * @param scope the catalogue domain's read scope
   * @param authentication the current authentication
   * @return {@code true} when every condition holds, {@code false} when the caller is not a relayed
   *     acting member
   * @throws ExchangeProblemException with the gateway's code for a relayed request the registry,
   *     the revocations or the grants refuse
   */
  @Transactional(readOnly = true)
  public boolean allowsInTransition(
      @NotNull String scope, @Nullable Authentication authentication) {
    return allowsScopeOrTransition(scope, authentication);
  }

  /**
   * Allows a {@code catalog/resolve} under the read scope of the catalogue domain its kind
   * resolves, or, until the catalogue scope transition ends, any usable capability (REQ-CATX-028).
   *
   * @param kind the request's catalogue; without one only the transition can allow the request
   * @param authentication the current authentication
   * @return {@code true} when every condition holds, {@code false} when the caller is not a relayed
   *     acting member
   * @throws ExchangeProblemException with the gateway's code for a relayed request the registry,
   *     the revocations or the grants refuse
   */
  @Transactional(readOnly = true)
  public boolean allowsResolve(
      @Nullable ExchangeCatalogKind kind, @Nullable Authentication authentication) {
    return allowsScopeOrTransition(
        kind == null ? null : resolveCapability(kind).getScope(), authentication);
  }

  /**
   * Returns the capability a {@code catalog/resolve} of one kind needs: the read capability of the
   * catalogue domain the kind resolves (REQ-CATX-028).
   *
   * @param kind the catalogue the references are looked up in
   * @return the domain's read capability
   */
  public static @NotNull ExchangeCapability resolveCapability(@NotNull ExchangeCatalogKind kind) {
    return switch (kind) {
      case BLUEPRINT -> ExchangeCapability.CATALOG_BLUEPRINTS_READ;
      case ITEM -> ExchangeCapability.CATALOG_ITEMS_READ;
      case MATERIAL -> ExchangeCapability.CATALOG_COMMODITIES_READ;
      case SHIP_TYPE -> ExchangeCapability.CATALOG_SHIPS_READ;
    };
  }

  /**
   * Allows a request that holds a scope or, until the catalogue scope transition ends, any usable
   * capability.
   *
   * @param scope the scope the request needs, {@code null} when only the transition can allow it
   * @param authentication the current authentication
   * @return {@code true} when allowed, {@code false} when the caller is not a relayed acting member
   * @throws ExchangeProblemException with the gateway's code for a relayed request the registry,
   *     the revocations or the grants refuse
   */
  private boolean allowsScopeOrTransition(
      @Nullable String scope, @Nullable Authentication authentication) {
    Optional<Set<String>> usable = usableScopes(authentication);
    if (usable.isEmpty()) {
      return false;
    }
    boolean held = scope != null && usable.get().contains(scope);
    if (!held && (!scopeTransition.open() || usable.get().isEmpty())) {
      throw refuse(REASON_SCOPE_MISSING, ExchangeProblemException.scopeMissing());
    }
    return true;
  }

  /**
   * Allows the gateway's relay of the anonymous public catalogue once the caller holds the gateway
   * role (REQ-CATX-016): no member, client or capability is involved, only the global switch.
   *
   * @return {@code true} while the global switch is on
   * @throws ExchangeProblemException {@code 503 EXCHANGE_DISABLED} while it is off or the settings
   *     row is missing
   */
  @Transactional(readOnly = true)
  public boolean allowsPublicCatalog() {
    refuseBySwitch(settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElse(null));
    return true;
  }

  /**
   * Tells whether a request this gate already admitted also holds a further capability, relayed and
   * granted, without refusing it otherwise.
   *
   * @param capability the further capability
   * @param authentication the admitted relayed authentication
   * @return {@code true} when the capability was relayed and the client is granted it
   */
  @Transactional(readOnly = true)
  public boolean holds(
      @NotNull ExchangeCapability capability, @NotNull Authentication authentication) {
    String authority = Roles.EXCHANGE_CAPABILITY_PREFIX + capability.getScope();
    if (!(authentication instanceof SubjectAuthentication subject)
        || subject.externalClient() == null
        || authentication.getAuthorities().stream()
            .noneMatch(a -> authority.equals(a.getAuthority()))) {
      return false;
    }
    return clientRepository
        .findWithCapabilitiesByClientId(subject.externalClient())
        .map(client -> client.getCapabilities().contains(capability))
        .orElse(false);
  }

  /**
   * Refuses an admitted request whose content needs a further capability the client does not hold.
   *
   * @param capability the further capability
   * @param authentication the admitted relayed authentication
   * @throws ExchangeProblemException {@code 403 SCOPE_MISSING} without the capability
   */
  @Transactional(readOnly = true)
  public void requireFurther(
      @NotNull ExchangeCapability capability, @NotNull Authentication authentication) {
    if (!holds(capability, authentication)) {
      throw furtherScopeMissing();
    }
  }

  /**
   * Counts and builds the refusal of a request whose body needs a further capability.
   *
   * @return the refusal
   */
  @NotNull
  public ExchangeProblemException furtherScopeMissing() {
    return refuse(REASON_FURTHER_SCOPE_MISSING, ExchangeProblemException.scopeMissing());
  }

  /**
   * Returns the scopes both relayed and granted, after the relay, switch and client checks.
   *
   * @param authentication the current authentication
   * @return the usable scopes, or empty after a counted refusal of a caller that is not relayed
   * @throws ExchangeProblemException for a relayed request the switch, the registry or a revocation
   *     refuses
   */
  @NotNull
  private Optional<Set<String>> usableScopes(@Nullable Authentication authentication) {
    if (!(authentication instanceof SubjectAuthentication subject)
        || subject.externalClient() == null
        || authentication.getAuthorities().stream()
            .noneMatch(a -> Roles.authority(Roles.EXCHANGE_MEMBER).equals(a.getAuthority()))) {
      count(REASON_NOT_RELAYED);
      return Optional.empty();
    }
    refuseBySwitch(settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElse(null));
    ExchangeClient client =
        clientRepository
            .findWithCapabilitiesByClientId(subject.externalClient())
            .orElseThrow(
                () -> refuse(REASON_CLIENT_UNKNOWN, ExchangeProblemException.clientNotAllowed()));
    if (client.getStatus() != ExchangeClientStatus.ACTIVE) {
      throw refuse(REASON_CLIENT_SUSPENDED, ExchangeProblemException.clientSuspended());
    }
    if (installationRevoked(subject)) {
      throw refuse(REASON_INSTALLATION_REVOKED, ExchangeProblemException.installationRevoked());
    }
    if (clientRevoked(subject, client)) {
      throw refuse(REASON_CLIENT_REVOKED, ExchangeProblemException.clientRevoked());
    }
    Set<String> granted =
        client.getCapabilities().stream()
            .map(ExchangeCapability::getScope)
            .collect(Collectors.toSet());
    Set<String> relayed =
        authentication.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .filter(a -> a.startsWith(Roles.EXCHANGE_CAPABILITY_PREFIX))
            .map(a -> a.substring(Roles.EXCHANGE_CAPABILITY_PREFIX.length()))
            .filter(granted::contains)
            .collect(Collectors.toSet());
    return Optional.of(relayed);
  }

  /**
   * Refuses a request the first switch that is off and covers it stops, in the switches'
   * declaration order, which is the gateway's order (REQ-XCH-025): the global switch for every
   * route, the bank switch for the bank route family (REQ-BXCH-006), the job-order family switch
   * for the job-order route family and then the job-order writes switch for its {@code POST}s
   * (REQ-OXCH-009). A missing settings row counts as every switch off.
   *
   * @param settings the settings row, or {@code null} when it is missing
   * @throws ExchangeProblemException with the gateway's code for the switch that stops the request
   */
  private void refuseBySwitch(@Nullable ExchangeSettings settings) {
    HttpServletRequest request = currentRequest();
    String method = request == null ? null : request.getMethod();
    String path = request == null ? null : request.getRequestURI();
    for (Map.Entry<ExchangeSwitch, ExchangeSwitchRefusal> entry : switchRefusals.entrySet()) {
      boolean on = settings != null && entry.getKey().isOn(settings);
      ExchangeSwitchRefusal refusal = entry.getValue();
      if (!on && refusal.covers().test(method, path)) {
        refusal.countFamily().run();
        throw refuse(refusal.reason(), refusal.problem().get());
      }
    }
  }

  /**
   * Returns the servlet request bound to the current thread.
   *
   * @return the request, or {@code null} outside a servlet request
   */
  private static @Nullable HttpServletRequest currentRequest() {
    return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes servlet
        ? servlet.getRequest()
        : null;
  }

  /**
   * Tells whether the calling installation was disconnected by the member.
   *
   * @param subject the acting member's authentication
   * @return {@code true} when the installation is known and revoked
   */
  private boolean installationRevoked(@NotNull SubjectAuthentication subject) {
    String key = subject.exchangeInstallationKey();
    if (key == null) {
      return false;
    }
    return installationRepository
        .findByKey(
            Objects.requireNonNull(subject.externalClient()),
            UUID.fromString(subject.subject()),
            key)
        .map(ExchangeInstallation::getRevokedAt)
        .isPresent();
  }

  /**
   * Tells whether the member disconnected the client at or after the second of the relayed
   * connection time, the time the gateway compared (REQ-XCH-008), taking the later of the stored
   * revocation and the mirror the gateway reads; a request relayed without a connection time counts
   * as connected before any disconnect.
   *
   * @param subject the acting member's authentication, relayed for an external client
   * @param client the relayed client's registry entry
   * @return {@code true} when a disconnect covers the token
   * @throws ExchangeProblemException {@code 503 REGISTRY_UNAVAILABLE} when the mirror cannot be
   *     read, so the request fails closed
   */
  private boolean clientRevoked(
      @NotNull SubjectAuthentication subject, @NotNull ExchangeClient client) {
    UUID member = UUID.fromString(subject.subject());
    Instant mirrored;
    try {
      mirrored =
          revocationMirror.revokedAt(Objects.requireNonNull(subject.externalClient()), member);
    } catch (RuntimeException e) {
      log.warn("The exchange revocations could not be read: {}", e.getClass().getSimpleName());
      throw refuse(REASON_REVOCATIONS_UNREADABLE, ExchangeProblemException.registryUnavailable(e));
    }
    Instant stored =
        clientRevocationRepository
            .findById(new ExchangeClientRevocation.Key(client.getId(), member))
            .map(ExchangeClientRevocation::getRevokedAt)
            .orElse(null);
    Instant revokedAt = later(mirrored, stored);
    if (revokedAt == null) {
      return false;
    }
    Long connectedAt = subject.exchangeConnectedAt();
    return connectedAt == null || connectedAt <= revokedAt.getEpochSecond();
  }

  /**
   * Returns the later of two optional points in time.
   *
   * @param first one time, or {@code null}
   * @param second the other time, or {@code null}
   * @return the later one, or {@code null} when both are absent
   */
  private static @Nullable Instant later(@Nullable Instant first, @Nullable Instant second) {
    if (first == null) {
      return second;
    }
    if (second == null) {
      return first;
    }
    return first.isAfter(second) ? first : second;
  }

  /**
   * Counts a refusal and returns the problem to throw for it.
   *
   * @param reason the bounded reason
   * @param problem the refusal with the gateway's code for the same situation
   * @return {@code problem}
   */
  private @NotNull ExchangeProblemException refuse(
      @NotNull String reason, @NotNull ExchangeProblemException problem) {
    count(reason);
    return problem;
  }

  /**
   * Counts a refusal.
   *
   * @param reason the bounded reason
   */
  private void count(@NotNull String reason) {
    meterRegistry
        .counter(ExchangeMetricNames.EXCHANGE_GATE_REFUSED, MetricNames.TAG_REASON, reason)
        .increment();
  }
}
