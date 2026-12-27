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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogKind;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.SubjectAuthentication;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class ExchangeGateTest {

  private static final java.util.UUID MEMBER =
      java.util.UUID.fromString("5f1d2c3b-0000-0000-0000-0000000000a1");
  private static final String KEY = "a".repeat(43);
  private static final Instant REVOKED_AT = Instant.parse("2026-09-27T10:00:00Z");
  private static final java.util.UUID CLIENT_ID =
      java.util.UUID.fromString("5f1d2c3b-0000-0000-0000-0000000000c1");
  private static final Instant TRANSITION_END = Instant.parse("2027-03-21T00:00:00Z");
  private static final String CONNECT = "exchange.connect";
  private static final String STARMAP = "exchange.catalog.starmap.read";
  private static final String ITEMS = "exchange.catalog.items.read";

  private final ExchangeClientRepository clientRepository = mock(ExchangeClientRepository.class);
  private final ExchangeSettingsRepository settingsRepository =
      mock(ExchangeSettingsRepository.class);
  private final ExchangeInstallationRepository installationRepository =
      mock(ExchangeInstallationRepository.class);
  private final ExchangeClientRevocationRepository clientRevocationRepository =
      mock(ExchangeClientRevocationRepository.class);
  private final ExchangeRevocationMirror revocationMirror = mock(ExchangeRevocationMirror.class);
  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
  private final AtomicBoolean toolSwitch = new AtomicBoolean(true);
  private final UserRepository users = mock(UserRepository.class);
  private final ExchangeGate gate = gateAt(TRANSITION_END.minusSeconds(1));

  private ExchangeClient client;
  private ExchangeSettings settings;

  @BeforeEach
  void setUp() {
    client = new ExchangeClient();
    client.setId(CLIENT_ID);
    client.setClientId("versekit");
    client.setStatus(ExchangeClientStatus.ACTIVE);
    client.setCapabilities(EnumSet.of(ExchangeCapability.CONNECT, ExchangeCapability.STOCK_READ));
    settings = new ExchangeSettings();
    settings.setEnabled(true);
    when(settingsRepository.findById(ExchangeSettings.SINGLETON_ID))
        .thenReturn(Optional.of(settings));
    when(clientRepository.findWithCapabilitiesByClientId("versekit"))
        .thenReturn(Optional.of(client));
    when(users.hasAnyRoleCode(MEMBER, Set.of("KRT_MEMBER", "ADMIN"))).thenReturn(true);
  }

  @Test
  void allowsARelayedAndGrantedCapability() {
    assertThat(gate.allows("exchange.stock.read", acting("versekit", "exchange.stock.read")))
        .isTrue();
    assertThat(gate.allowsInTransition(STARMAP, acting("versekit", "exchange.connect"))).isTrue();
  }

  @Test
  void refusesACapabilityThatWasRelayedButNotGrantedAsTheGatewayDoes() {
    assertRefused(
        () -> gate.allows("exchange.stock.write", acting("versekit", "exchange.stock.write")),
        HttpStatus.FORBIDDEN,
        "SCOPE_MISSING");
    assertRefused(
        () -> gate.allowsInTransition(STARMAP, acting("versekit", "exchange.stock.write")),
        HttpStatus.FORBIDDEN,
        "SCOPE_MISSING");
    assertThat(refused(ExchangeGate.REASON_SCOPE_MISSING)).isEqualTo(2);
  }

  @Test
  void refusesACapabilityThatWasGrantedButNotRelayedAsTheGatewayDoes() {
    assertRefused(
        () -> gate.allows("exchange.stock.read", acting("versekit", "exchange.connect")),
        HttpStatus.FORBIDDEN,
        "SCOPE_MISSING");
  }

  @Test
  void refusesAnythingButARelayedActingMemberWithoutAnExchangeCode() {
    assertThat(gate.allows(CONNECT, null)).isFalse();
    assertThat(
            gate.allows(
                CONNECT,
                new TestingAuthenticationToken("s", "c", "ROLE_EXCHANGE_MEMBER", "ROLE_ADMIN")))
        .isFalse();
    assertThat(gate.allows(CONNECT, acting(null, "exchange.connect"))).isFalse();
    assertThat(refused(ExchangeGate.REASON_NOT_RELAYED)).isEqualTo(3);
  }

  @Test
  void refusesWhileTheSwitchIsOffAsTheGatewayDoes() {
    settings.setEnabled(false);

    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.SERVICE_UNAVAILABLE,
        "EXCHANGE_DISABLED");
    assertThat(refused(ExchangeGate.REASON_SWITCH_OFF)).isEqualTo(1);
  }

  @Test
  void allowsThePublicCatalogueOnlyWhileTheGlobalSwitchIsOn() {
    onPath("/api/v1/exchange/public/catalog/domains/items");

    assertThat(gate.allowsPublicCatalog()).isTrue();

    settings.setEnabled(false);
    assertRefused(gate::allowsPublicCatalog, HttpStatus.SERVICE_UNAVAILABLE, "EXCHANGE_DISABLED");
    when(settingsRepository.findById(ExchangeSettings.SINGLETON_ID)).thenReturn(Optional.empty());
    assertRefused(gate::allowsPublicCatalog, HttpStatus.SERVICE_UNAVAILABLE, "EXCHANGE_DISABLED");
    assertThat(refused(ExchangeGate.REASON_SWITCH_OFF)).isEqualTo(2);
  }

  @Test
  void refusesTheBankRouteFamilyWhileTheBankSwitchIsOffAsTheGatewayDoes() {
    onPath("/api/v1/exchange/bank/accounts");

    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.SERVICE_UNAVAILABLE,
        "BANK_EXCHANGE_DISABLED");
    onPath("/api/v1/exchange/bank");
    assertRefused(
        () -> gate.allows("exchange.stock.read", acting("versekit", "exchange.stock.read")),
        HttpStatus.SERVICE_UNAVAILABLE,
        "BANK_EXCHANGE_DISABLED");
    assertThat(refused(ExchangeGate.REASON_BANK_SWITCH_OFF)).isEqualTo(2);
    assertThat(
            meterRegistry
                .counter(
                    ExchangeMetricNames.EXCHANGE_BANK_REFUSED,
                    MetricNames.TAG_REASON,
                    "switched_off")
                .count())
        .isEqualTo(2);
  }

  @Test
  void theGlobalSwitchWinsOverTheBankSwitch() {
    settings.setEnabled(false);
    onPath("/api/v1/exchange/bank/accounts");

    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.SERVICE_UNAVAILABLE,
        "EXCHANGE_DISABLED");
    assertThat(refused(ExchangeGate.REASON_BANK_SWITCH_OFF)).isZero();
  }

  @Test
  void admitsTheBankRouteFamilyWhileTheBankSwitchIsOn() {
    settings.setBankEnabled(true);
    onPath("/api/v1/exchange/bank/accounts");

    assertThat(gate.allows(CONNECT, acting("versekit", "exchange.connect"))).isTrue();
  }

  @Test
  void theBankSwitchLeavesEveryOtherRouteAlone() {
    onPath("/api/v1/exchange/me/stock");
    assertThat(gate.allows("exchange.stock.read", acting("versekit", "exchange.stock.read")))
        .isTrue();
    onPath("/api/v1/exchange/bankers");
    assertThat(gate.allows(CONNECT, acting("versekit", "exchange.connect"))).isTrue();
  }

  @Test
  void refusesTheJobOrderFamilyWhileItsSwitchIsOffAsTheGatewayDoes() {
    settings.setJobOrderWritesEnabled(true);

    onRequest("GET", "/api/v1/exchange/job-orders");
    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.SERVICE_UNAVAILABLE,
        "JOB_ORDER_EXCHANGE_DISABLED");
    onRequest("POST", "/api/v1/exchange/job-orders/1/cancel");
    assertRefused(
        () -> gate.allows("exchange.stock.read", acting("versekit", "exchange.stock.read")),
        HttpStatus.SERVICE_UNAVAILABLE,
        "JOB_ORDER_EXCHANGE_DISABLED");
    onRequest("GET", "/api/v1/exchange/job%2Dorders/feed");
    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.SERVICE_UNAVAILABLE,
        "JOB_ORDER_EXCHANGE_DISABLED");

    assertThat(refused(ExchangeGate.REASON_JOB_ORDER_SWITCH_OFF)).isEqualTo(3);
    assertThat(jobOrderRefused("switched_off")).isEqualTo(3);
    assertThat(jobOrderRefused("writes_switched_off")).isZero();
  }

  @Test
  void refusesAJobOrderWriteWhileTheWritesSwitchIsOffAndKeepsTheReads() {
    settings.setJobOrdersEnabled(true);

    onRequest("POST", "/api/v1/exchange/job-orders");
    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.SERVICE_UNAVAILABLE,
        "JOB_ORDER_WRITES_DISABLED");
    onRequest("POST", "/api/v1/exchange/job-orders/1/target");
    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.SERVICE_UNAVAILABLE,
        "JOB_ORDER_WRITES_DISABLED");
    onRequest("GET", "/api/v1/exchange/job-orders/create-options");
    assertThat(gate.allows(CONNECT, acting("versekit", "exchange.connect"))).isTrue();

    assertThat(refused(ExchangeGate.REASON_JOB_ORDER_WRITES_SWITCH_OFF)).isEqualTo(2);
    assertThat(jobOrderRefused("writes_switched_off")).isEqualTo(2);
    assertThat(jobOrderRefused("switched_off")).isZero();
  }

  @Test
  void theGlobalSwitchWinsOverTheJobOrderSwitches() {
    settings.setEnabled(false);
    onRequest("POST", "/api/v1/exchange/job-orders");

    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.SERVICE_UNAVAILABLE,
        "EXCHANGE_DISABLED");
    assertThat(refused(ExchangeGate.REASON_JOB_ORDER_SWITCH_OFF)).isZero();
    assertThat(refused(ExchangeGate.REASON_JOB_ORDER_WRITES_SWITCH_OFF)).isZero();
  }

  @Test
  void admitsJobOrderWritesWhileBothJobOrderSwitchesAreOn() {
    settings.setJobOrdersEnabled(true);
    settings.setJobOrderWritesEnabled(true);
    onRequest("POST", "/api/v1/exchange/job-orders/1/comment");

    assertThat(gate.allows(CONNECT, acting("versekit", "exchange.connect"))).isTrue();
  }

  @Test
  void theJobOrderSwitchesLeaveEveryOtherRouteAlone() {
    onRequest("POST", "/api/v1/exchange/me/stock/changes");
    assertThat(gate.allows(CONNECT, acting("versekit", "exchange.connect"))).isTrue();
    onRequest("GET", "/api/v1/exchange/me/store-choices/job-orders");
    assertThat(gate.allows(CONNECT, acting("versekit", "exchange.connect"))).isTrue();
    onRequest("POST", "/api/v1/exchange/job-orders-archive");
    assertThat(gate.allows(CONNECT, acting("versekit", "exchange.connect"))).isTrue();
  }

  @Test
  void refusesTheTradeRouteFamilyWhileTheRouteToolIsOffAsTheGatewayDoes() {
    toolSwitch.set(false);
    onPath("/api/v1/exchange/trade-routes/catalog");
    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.NOT_FOUND,
        "TRADE_ROUTES_DISABLED");
    onRequest("POST", "/api/v1/exchange/trade%2Droutes/jobs/search");
    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.NOT_FOUND,
        "TRADE_ROUTES_DISABLED");

    assertThat(refused(ExchangeGate.REASON_TRADE_ROUTE_SWITCH_OFF)).isEqualTo(2);
  }

  @Test
  void theGlobalSwitchAndTheScopeComeBeforeTheRouteToolsSwitch() {
    toolSwitch.set(false);
    onPath("/api/v1/exchange/trade-routes/catalog");
    assertRefused(
        () -> gate.allows("exchange.traderoutes.plan", acting("versekit", CONNECT)),
        HttpStatus.FORBIDDEN,
        "SCOPE_MISSING");
    settings.setEnabled(false);
    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", CONNECT)),
        HttpStatus.SERVICE_UNAVAILABLE,
        "EXCHANGE_DISABLED");

    assertThat(refused(ExchangeGate.REASON_TRADE_ROUTE_SWITCH_OFF)).isZero();
  }

  @Test
  void refusesATradeRouteRequestOfAMemberWithoutTheRouteToolsGate() {
    when(users.hasAnyRoleCode(MEMBER, Set.of("KRT_MEMBER", "ADMIN"))).thenReturn(false);
    onPath("/api/v1/exchange/trade-routes/settings");
    assertThat(gate.allows(CONNECT, acting("versekit", CONNECT))).isFalse();
    onPath("/api/v1/exchange/me/stock");
    assertThat(gate.allows(CONNECT, acting("versekit", CONNECT))).isTrue();

    assertThat(refused(ExchangeGate.REASON_TRADE_ROUTE_NOT_PERMITTED)).isEqualTo(1);
    assertThat(refused(ExchangeGate.REASON_NOT_RELAYED)).isZero();
  }

  @Test
  void theRouteToolsSwitchLeavesEveryOtherRouteAlone() {
    onPath("/api/v1/exchange/trade-routes/catalog");
    assertThat(gate.allows(CONNECT, acting("versekit", CONNECT))).isTrue();
    toolSwitch.set(false);
    onPath("/api/v1/exchange/trade-routes-archive");
    assertThat(gate.allows(CONNECT, acting("versekit", CONNECT))).isTrue();
  }

  @Test
  void aFurtherCapabilityMustBeRelayedAndGranted() {
    gate.requireFurther(ExchangeCapability.STOCK_READ, acting("versekit", "exchange.stock.read"));

    assertRefused(
        () -> gate.requireFurther(ExchangeCapability.STOCK_READ, acting("versekit", CONNECT)),
        HttpStatus.FORBIDDEN,
        "SCOPE_MISSING");
    assertRefused(
        () ->
            gate.requireFurther(
                ExchangeCapability.HANGAR_READ, acting("versekit", "exchange.hangar.read")),
        HttpStatus.FORBIDDEN,
        "SCOPE_MISSING");
    assertThat(refused(ExchangeGate.REASON_FURTHER_SCOPE_MISSING)).isEqualTo(2);
    assertThat(refused(ExchangeGate.REASON_SCOPE_MISSING)).isZero();
  }

  @Test
  void refusesAnUnknownOrSuspendedClientAsTheGatewayDoes() {
    when(clientRepository.findWithCapabilitiesByClientId("stranger")).thenReturn(Optional.empty());
    assertRefused(
        () -> gate.allows(CONNECT, acting("stranger", "exchange.connect")),
        HttpStatus.FORBIDDEN,
        "CLIENT_NOT_ALLOWED");

    client.setStatus(ExchangeClientStatus.SUSPENDED);
    assertRefused(
        () -> gate.allows("exchange.stock.read", acting("versekit", "exchange.stock.read")),
        HttpStatus.FORBIDDEN,
        "CLIENT_SUSPENDED");

    assertThat(refused(ExchangeGate.REASON_CLIENT_UNKNOWN)).isEqualTo(1);
    assertThat(refused(ExchangeGate.REASON_CLIENT_SUSPENDED)).isEqualTo(1);
  }

  @Test
  void refusesARevokedInstallationAsTheGatewayDoes() {
    ExchangeInstallation revoked = new ExchangeInstallation();
    revoked.setRevokedAt(REVOKED_AT);
    when(installationRepository.findByKey("versekit", MEMBER, KEY))
        .thenReturn(Optional.of(revoked));

    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.UNAUTHORIZED,
        "INSTALLATION_REVOKED");
    assertThat(refused(ExchangeGate.REASON_INSTALLATION_REVOKED)).isEqualTo(1);
  }

  @Test
  void refusesAConnectionMadeAtOrBeforeTheMembersDisconnectOfTheClient() {
    when(revocationMirror.revokedAt("versekit", MEMBER)).thenReturn(REVOKED_AT);
    long second = REVOKED_AT.getEpochSecond();

    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", second - 60, "exchange.connect")),
        HttpStatus.UNAUTHORIZED,
        "CLIENT_REVOKED");
    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", second, "exchange.connect")),
        HttpStatus.UNAUTHORIZED,
        "CLIENT_REVOKED");
    assertThat(refused(ExchangeGate.REASON_CLIENT_REVOKED)).isEqualTo(2);
  }

  @Test
  void allowsAConnectionMadeAfterTheDisconnect() {
    when(revocationMirror.revokedAt("versekit", MEMBER)).thenReturn(REVOKED_AT);

    assertThat(gate.allows(CONNECT, acting("versekit", REVOKED_AT.getEpochSecond() + 1, CONNECT)))
        .isTrue();
  }

  @Test
  void aRequestRelayedWithoutAConnectionTimeCountsAsConnectedBeforeTheDisconnect() {
    assertThat(gate.allows(CONNECT, acting("versekit", "exchange.connect"))).isTrue();

    when(revocationMirror.revokedAt("versekit", MEMBER)).thenReturn(REVOKED_AT);

    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", "exchange.connect")),
        HttpStatus.UNAUTHORIZED,
        "CLIENT_REVOKED");
    assertThat(refused(ExchangeGate.REASON_CLIENT_REVOKED)).isEqualTo(1);
  }

  @Test
  void refusesAStoredDisconnectTheMirrorDoesNotCarry() {
    when(revocationMirror.revokedAt("versekit", MEMBER)).thenReturn(null);
    storedRevocation(REVOKED_AT);
    long second = REVOKED_AT.getEpochSecond();

    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", second, "exchange.connect")),
        HttpStatus.UNAUTHORIZED,
        "CLIENT_REVOKED");
    assertThat(gate.allows(CONNECT, acting("versekit", second + 1, "exchange.connect"))).isTrue();
    assertThat(refused(ExchangeGate.REASON_CLIENT_REVOKED)).isEqualTo(1);
  }

  @Test
  void comparesWithTheLaterOfTheStoredAndTheMirroredDisconnect() {
    Instant later = REVOKED_AT.plusSeconds(600);
    long between = REVOKED_AT.getEpochSecond() + 1;
    when(revocationMirror.revokedAt("versekit", MEMBER)).thenReturn(REVOKED_AT);
    storedRevocation(later);

    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", between, "exchange.connect")),
        HttpStatus.UNAUTHORIZED,
        "CLIENT_REVOKED");

    when(revocationMirror.revokedAt("versekit", MEMBER)).thenReturn(later);
    storedRevocation(REVOKED_AT);

    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", between, "exchange.connect")),
        HttpStatus.UNAUTHORIZED,
        "CLIENT_REVOKED");
    assertThat(gate.allows(CONNECT, acting("versekit", later.getEpochSecond() + 1, CONNECT)))
        .isTrue();
  }

  @Test
  void anUnreadableMirrorFailsClosedAsTheGatewayDoes() {
    when(revocationMirror.revokedAt("versekit", MEMBER))
        .thenThrow(new RedisConnectionFailureException("down"));

    assertRefused(
        () -> gate.allows(CONNECT, acting("versekit", REVOKED_AT.getEpochSecond(), CONNECT)),
        HttpStatus.SERVICE_UNAVAILABLE,
        "REGISTRY_UNAVAILABLE");
    assertThat(refused(ExchangeGate.REASON_REVOCATIONS_UNREADABLE)).isEqualTo(1);
  }

  @Test
  void aCatalogueReadWithItsDomainScopeIsAllowedOnEitherSideOfTheTransitionEnd() {
    client.setCapabilities(
        EnumSet.of(ExchangeCapability.CONNECT, ExchangeCapability.CATALOG_STARMAP_READ));

    for (Instant now :
        List.of(TRANSITION_END.minusSeconds(1), TRANSITION_END, TRANSITION_END.plusSeconds(1))) {
      assertThat(gateAt(now).allowsInTransition(STARMAP, acting("versekit", STARMAP))).isTrue();
    }
  }

  @Test
  void anyOtherUsableScopeIsAllowedBeforeTheTransitionEndAndScopeMissingFromIt() {
    assertThat(
            gateAt(TRANSITION_END.minusSeconds(1))
                .allowsInTransition(STARMAP, acting("versekit", CONNECT)))
        .isTrue();

    for (Instant now : List.of(TRANSITION_END, TRANSITION_END.plusSeconds(1))) {
      ExchangeGate ended = gateAt(now);
      assertRefused(
          () -> ended.allowsInTransition(STARMAP, acting("versekit", CONNECT)),
          HttpStatus.FORBIDDEN,
          "SCOPE_MISSING");
    }
    assertThat(refused(ExchangeGate.REASON_SCOPE_MISSING)).isEqualTo(2);
  }

  @Test
  void aResolveNeedsTheScopeOfTheDomainItsKindResolvesOnceTheTransitionEnded() {
    client.setCapabilities(
        EnumSet.of(ExchangeCapability.CONNECT, ExchangeCapability.CATALOG_ITEMS_READ));
    ExchangeGate ended = gateAt(TRANSITION_END);

    assertThat(ended.allowsResolve(ExchangeCatalogKind.ITEM, acting("versekit", ITEMS))).isTrue();
    assertRefused(
        () -> ended.allowsResolve(ExchangeCatalogKind.SHIP_TYPE, acting("versekit", ITEMS)),
        HttpStatus.FORBIDDEN,
        "SCOPE_MISSING");
    assertRefused(
        () -> ended.allowsResolve(null, acting("versekit", ITEMS)),
        HttpStatus.FORBIDDEN,
        "SCOPE_MISSING");
    assertThat(
            gateAt(TRANSITION_END.minusSeconds(1))
                .allowsResolve(ExchangeCatalogKind.SHIP_TYPE, acting("versekit", ITEMS)))
        .isTrue();
  }

  @Test
  void theTransitionChecksStillRefuseACallerThatIsNotRelayed() {
    assertThat(gate.allowsInTransition(STARMAP, null)).isFalse();
    assertThat(gate.allowsResolve(ExchangeCatalogKind.ITEM, null)).isFalse();
    assertThat(refused(ExchangeGate.REASON_NOT_RELAYED)).isEqualTo(2);
  }

  @AfterEach
  void tearDown() {
    RequestContextHolder.resetRequestAttributes();
  }

  /**
   * Builds the gate on a clock fixed at the given instant.
   *
   * @param now the instant the catalogue scope transition is judged at
   * @return the gate
   */
  private @NotNull ExchangeGate gateAt(@NotNull Instant now) {
    return new ExchangeGate(
        clientRepository,
        settingsRepository,
        installationRepository,
        clientRevocationRepository,
        revocationMirror,
        meterRegistry,
        new ExchangeBankMetrics(meterRegistry),
        new ExchangeJobOrderMetrics(meterRegistry),
        new ExchangeScopeTransition(
            new ExchangeScopeTransitionProperties(TRANSITION_END),
            Clock.fixed(now, ZoneOffset.UTC)),
        new TradeRouteExchangeAccess(toolSwitch::get, users));
  }

  /**
   * Binds a request for a backend path to the current thread, as the dispatcher does.
   *
   * @param path the request URI
   */
  private static void onPath(@NotNull String path) {
    onRequest("GET", path);
  }

  /**
   * Binds a request with a method and a backend path to the current thread, as the dispatcher does.
   *
   * @param method the HTTP method
   * @param path the request URI
   */
  private static void onRequest(@NotNull String method, @NotNull String path) {
    RequestContextHolder.setRequestAttributes(
        new ServletRequestAttributes(new MockHttpServletRequest(method, path)));
  }

  /**
   * Reads one job-order refusal counter.
   *
   * @param reason the reason
   * @return the count
   */
  private double jobOrderRefused(@NotNull String reason) {
    return meterRegistry
        .counter(ExchangeMetricNames.EXCHANGE_JOB_ORDER_REFUSED, MetricNames.TAG_REASON, reason)
        .count();
  }

  /**
   * Stores the member's disconnect of the client in the database.
   *
   * @param revokedAt the stored revocation time
   */
  private void storedRevocation(@NotNull Instant revokedAt) {
    when(clientRevocationRepository.findById(new ExchangeClientRevocation.Key(CLIENT_ID, MEMBER)))
        .thenReturn(
            Optional.of(
                new ExchangeClientRevocation(
                    new ExchangeClientRevocation.Key(CLIENT_ID, MEMBER), revokedAt)));
  }

  /**
   * Asserts the gate refuses a call with an exchange problem of the given status and code.
   *
   * @param call the gate call
   * @param status the expected status
   * @param code the expected exchange code
   */
  private static void assertRefused(
      @NotNull ThrowingCallable call, @NotNull HttpStatus status, @NotNull String code) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            ExchangeProblemException.class,
            problem -> {
              assertThat(problem.status()).isEqualTo(status);
              assertThat(problem.code()).isEqualTo(code);
            });
  }

  /**
   * Builds an acting member's exchange authentication relayed without a connection time.
   *
   * @param externalClient the relayed client, or {@code null}
   * @param scopes the relayed scopes
   * @return the authentication
   */
  private static @NotNull Acting acting(
      @Nullable String externalClient, String @NotNull ... scopes) {
    return acting(externalClient, null, scopes);
  }

  /**
   * Builds an acting member's exchange authentication.
   *
   * @param externalClient the relayed client, or {@code null}
   * @param connectedAt the relayed connection time in epoch seconds, or {@code null}
   * @param scopes the relayed scopes
   * @return the authentication
   */
  private static @NotNull Acting acting(
      @Nullable String externalClient, @Nullable Long connectedAt, String @NotNull ... scopes) {
    List<SimpleGrantedAuthority> authorities =
        new java.util.ArrayList<>(List.of(new SimpleGrantedAuthority("ROLE_EXCHANGE_MEMBER")));
    for (String scope : scopes) {
      authorities.add(new SimpleGrantedAuthority("XCH_CAPABILITY:" + scope));
    }
    return new Acting(externalClient, connectedAt, authorities);
  }

  /**
   * Reads one refusal counter.
   *
   * @param reason the reason
   * @return the count
   */
  private double refused(@NotNull String reason) {
    return meterRegistry
        .counter(ExchangeMetricNames.EXCHANGE_GATE_REFUSED, MetricNames.TAG_REASON, reason)
        .count();
  }

  /** A token-less exchange authentication, like the acting member's. */
  private static final class Acting extends AbstractAuthenticationToken
      implements SubjectAuthentication {

    private final @Nullable String externalClient;
    private final @Nullable Long connectedAt;

    /**
     * Creates it.
     *
     * @param externalClient the relayed client, or {@code null}
     * @param connectedAt the relayed connection time, or {@code null}
     * @param authorities the authorities
     */
    Acting(
        @Nullable String externalClient,
        @Nullable Long connectedAt,
        @NotNull List<SimpleGrantedAuthority> authorities) {
      super(authorities);
      this.externalClient = externalClient;
      this.connectedAt = connectedAt;
      setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
      return "";
    }

    @Override
    public Object getPrincipal() {
      return subject();
    }

    @Override
    public @NotNull String subject() {
      return MEMBER.toString();
    }

    @Override
    public @Nullable String exchangeInstallationKey() {
      return externalClient == null ? null : KEY;
    }

    @Override
    public @Nullable String externalClient() {
      return externalClient;
    }

    @Override
    public @Nullable Long exchangeConnectedAt() {
      return connectedAt;
    }
  }
}
