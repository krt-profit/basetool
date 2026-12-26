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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Who reaches the trade-route family of the exchange, asked of every endpoint it has
 * (REQ-TRADE-165, REQ-TXCH-001).
 */
@SpringBootTest
class ExchangeTradeRouteGateTest {

  private static final String EVERY_SCOPE =
      Arrays.stream(ExchangeCapability.values())
          .map(ExchangeCapability::getScope)
          .collect(Collectors.joining(","));

  /** Holds what any write of the family asks for, since a body is checked before the caller. */
  private static final String BODY =
      """
      {
        "startId": "%1$s",
        "jobId": "%1$s", "routeIndex": 0, "contentVersion": 0, "labelVersion": 0, "name": "Ore run",
        "flightId": "%1$s", "routeCounter": 0, "marks": [], "fromStep": 0, "toStep": 1,
        "stepCounter": 0, "ticked": false, "version": 0,
        "base": {"jobId": "%1$s", "routeIndex": 0}, "stop": 0, "position": 0,
        "savedRouteId": "%1$s", "code": "ABC-DEF-GHJ", "ships": [{"hangarShip": "%1$s"}],
        "scale": "DANGER", "terminal": {"bt": "%1$s"}, "value": 1
      }
      """
          .formatted(UUID.randomUUID());

  @Autowired private WebApplicationContext context;
  @Autowired private RequestMappingHandlerMapping requestMappingHandlerMapping;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private ExchangeTradeRouteWorld world;

  @BeforeEach
  void setUp() {
    world = new ExchangeTradeRouteWorld(context, committed);
  }

  @AfterEach
  void tearDown() {
    world.close();
  }

  @Test
  void anAccountWithBankRolesOnlyIsRefusedEveryEndpointAMemberReaches() throws Exception {
    UUID banker = world.member(Roles.BANK_EMPLOYEE);

    for (Endpoint endpoint : endpoints()) {
      assertThat(call(endpoint, banker).getStatus()).as("bank role on %s", endpoint).isEqualTo(403);
      assertThat(call(endpoint, world.member()).getStatus())
          .as("member on %s", endpoint)
          .isNotEqualTo(403);
    }
  }

  @Test
  void aSwitchedOffToolHasNoEndpoint() throws Exception {
    world.switchTool(false);

    for (Endpoint endpoint : endpoints()) {
      ExchangeTradeRouteWorld.assertRefused(
          call(endpoint, world.member()), 404, "TRADE_ROUTES_DISABLED");
    }
  }

  @NotNull
  private MockHttpServletResponse call(@NotNull Endpoint endpoint, @NotNull UUID actor)
      throws Exception {
    return world.perform(
        request(endpoint.method(), endpoint.path())
            .contentType(MediaType.APPLICATION_JSON)
            .content(BODY),
        actor,
        world.client(),
        EVERY_SCOPE);
  }

  @NotNull
  private List<Endpoint> endpoints() {
    List<Endpoint> endpoints =
        requestMappingHandlerMapping.getHandlerMethods().keySet().stream()
            .flatMap(mapping ->
                mapping.getMethodsCondition().getMethods().stream()
                    .flatMap(method ->
                        mapping.getPatternValues().stream()
                            .filter(path -> path.startsWith(ExchangeTradeRouteWorld.PATH))
                            .map(path ->
                                new Endpoint(
                                    method.asHttpMethod(),
                                    path.replaceAll("\\{[^}]+}", UUID.randomUUID().toString())))))
            .toList();
    assertThat(endpoints)
        .extracting(Endpoint::path)
        .contains(
            ExchangeTradeRouteWorld.PATH + "/catalog",
            ExchangeTradeRouteWorld.PATH + "/jobs/search",
            ExchangeTradeRouteWorld.PATH + "/saved-routes",
            ExchangeTradeRouteWorld.PATH + "/stop-ratings",
            ExchangeTradeRouteWorld.PATH + "/flight");
    return endpoints;
  }

  /**
   * One endpoint of the family.
   *
   * @param method the HTTP method
   * @param path a path that matches it
   */
  private record Endpoint(@NotNull HttpMethod method, @NotNull String path) {}
}
