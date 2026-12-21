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

package de.greluc.krt.profit.basetool.ingest.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import de.greluc.krt.profit.basetool.ingest.config.ExchangeScopeTransitionProperties;
import de.greluc.krt.profit.basetool.ingest.gate.CatalogScopeTransition;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistry;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.JsonNode;

/**
 * Holding {@code catalog/locations} and {@code catalog/resolve} to their catalogue domain's read
 * scope on either side of the scope transition's end (REQ-CATX-028).
 */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogScopesTest {

  private static final Instant ENDED = Instant.parse("2000-01-01T00:00:00Z");
  private static final Instant RUNNING = Instant.parse("2099-01-01T00:00:00Z");
  private static final String CONNECT = "exchange.connect";
  private static final ResponseEntity<?> SCOPE_MISSING =
      ResponseEntity.status(HttpStatus.FORBIDDEN).build();
  private static final ResponseEntity<?> FAILED =
      ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();

  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

  @Mock private ExchangeRefusals refusals;
  @Mock private ExchangeRelayResponses responses;

  @Test
  void locationsWithoutTheStarmapScopeAreScopeMissingOnceTheTransitionEnded() {
    doReturn(SCOPE_MISSING).when(responses).scopeMissing();

    assertThat(scopes(ENDED).admitLocations(request(CONNECT))).isSameAs(SCOPE_MISSING);

    verify(refusals).count(ExchangeRefusals.SCOPE_MISSING, ExchangeTestSupport.CLIENT);
    assertThat(uses(CatalogScopeTransition.ROUTE_LOCATIONS)).isZero();
  }

  @Test
  void locationsWithTheStarmapScopeRunOnceTheTransitionEnded() {
    assertThat(
            scopes(ENDED).admitLocations(request(CONNECT, ExchangeCatalogScopes.LOCATIONS_SCOPE)))
        .isNull();

    verifyNoInteractions(refusals, responses);
    assertThat(uses(CatalogScopeTransition.ROUTE_LOCATIONS)).isZero();
  }

  @Test
  void aResolveWithAnotherKindsScopeIsScopeMissingOnceTheTransitionEnded() {
    doReturn(SCOPE_MISSING).when(responses).scopeMissing();

    assertThat(
            scopes(ENDED)
                .admitResolve(
                    body("{\"kind\":\"SHIP_TYPE\",\"refs\":[{\"name\":\"x\"}]}"),
                    request(CONNECT, "exchange.catalog.items.read")))
        .isSameAs(SCOPE_MISSING);

    verify(refusals).count(ExchangeRefusals.SCOPE_MISSING, ExchangeTestSupport.CLIENT);
    assertThat(uses(CatalogScopeTransition.ROUTE_RESOLVE)).isZero();
  }

  @Test
  void aResolveWithoutAnyKindsScopeIsScopeMissingOnceTheTransitionEnded() {
    doReturn(SCOPE_MISSING).when(responses).scopeMissing();

    assertThat(
            scopes(ENDED)
                .admitResolve(
                    body("{\"kind\":\"ITEM\",\"refs\":[{\"name\":\"x\"}]}"), request(CONNECT)))
        .isSameAs(SCOPE_MISSING);

    verify(refusals).count(ExchangeRefusals.SCOPE_MISSING, ExchangeTestSupport.CLIENT);
  }

  @Test
  void aResolveWithItsKindsScopeRunsOnceTheTransitionEnded() {
    assertThat(
            scopes(ENDED)
                .admitResolve(
                    body("{\"kind\":\"SHIP_TYPE\",\"refs\":[{\"name\":\"x\"}]}"),
                    request(CONNECT, "exchange.catalog.ships.read")))
        .isNull();

    verifyNoInteractions(refusals, responses);
    assertThat(uses(CatalogScopeTransition.ROUTE_RESOLVE)).isZero();
  }

  @Test
  void aResolveOfAnUnknownOrMissingKindIsLeftToTheSchemaCheckOnceTheTransitionEnded() {
    ExchangeCatalogScopes scopes = scopes(ENDED);
    MockHttpServletRequest request = request(CONNECT, "exchange.catalog.items.read");

    assertThat(
            scopes.admitResolve(
                body("{\"kind\":\"SPACESHIP\",\"refs\":[{\"name\":\"x\"}]}"), request))
        .isNull();
    assertThat(scopes.admitResolve(body("{\"refs\":[{\"name\":\"x\"}]}"), request)).isNull();
    assertThat(scopes.admitResolve(body("{\"kind\":1,\"refs\":[{\"name\":\"x\"}]}"), request))
        .isNull();

    verifyNoInteractions(refusals, responses);
    assertThat(uses(CatalogScopeTransition.ROUTE_RESOLVE)).isZero();
  }

  @Test
  void aRequestWithoutTheDomainScopeIsAdmittedAndCountedWhileTheTransitionRuns() {
    ExchangeCatalogScopes scopes = scopes(RUNNING);

    assertThat(scopes.admitLocations(request(CONNECT))).isNull();
    assertThat(
            scopes.admitResolve(
                body("{\"kind\":\"MATERIAL\",\"refs\":[{\"name\":\"x\"}]}"), request(CONNECT)))
        .isNull();

    verifyNoInteractions(refusals, responses);
    assertThat(uses(CatalogScopeTransition.ROUTE_LOCATIONS)).isEqualTo(1.0);
    assertThat(uses(CatalogScopeTransition.ROUTE_RESOLVE)).isEqualTo(1.0);
  }

  @Test
  void aRequestTheGateDidNotAdmitIsARelayFailure() {
    doReturn(FAILED).when(responses).failed();

    assertThat(scopes(RUNNING).admitLocations(new MockHttpServletRequest())).isSameAs(FAILED);

    verifyNoInteractions(refusals);
    assertThat(uses(CatalogScopeTransition.ROUTE_LOCATIONS)).isZero();
  }

  /**
   * Builds the controller step on a transition that ends at the given instant, read on the system
   * clock.
   *
   * @param end the end of the transition
   * @return the controller step
   */
  private @NotNull ExchangeCatalogScopes scopes(@NotNull Instant end) {
    return new ExchangeCatalogScopes(
        new CatalogScopeTransition(new ExchangeScopeTransitionProperties(end), meterRegistry),
        refusals,
        responses);
  }

  /**
   * Builds a request the gate admitted for the test client with exactly the given usable
   * capabilities.
   *
   * @param capabilities the capabilities both the token and the registry hold
   * @return the request
   */
  private static @NotNull MockHttpServletRequest request(@NotNull String... capabilities) {
    Set<String> usable = Set.of(capabilities);
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setAttribute(
        ExchangeRequestContext.ATTRIBUTE,
        new ExchangeRequestContext(
            ExchangeTestSupport.CLIENT,
            "member",
            "thumbprint",
            usable,
            new ExchangeRegistry.Client(
                "VerseKit", true, usable, null, null, null, null, null, null),
            null));
    return request;
  }

  /**
   * Parses a resolve request body.
   *
   * @param json the body as sent
   * @return the parsed body
   */
  private static @NotNull JsonNode body(@NotNull String json) {
    return ExchangeTestSupport.MAPPER.readTree(json);
  }

  /**
   * Reads the transition counter of the test client on one route.
   *
   * @param route the {@code route} label
   * @return the count, {@code 0} when the counter does not exist
   */
  private double uses(@NotNull String route) {
    Counter counter =
        meterRegistry
            .find(MetricNames.EXCHANGE_SCOPE_TRANSITION_USES)
            .tag(MetricNames.TAG_CLIENT_ID, ExchangeTestSupport.CLIENT)
            .tag(MetricNames.TAG_ROUTE, route)
            .counter();
    return counter == null ? 0.0 : counter.count();
  }
}
