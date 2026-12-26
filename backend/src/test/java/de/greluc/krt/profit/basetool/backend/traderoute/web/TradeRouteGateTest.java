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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** What the route tool answers while it is switched off (REQ-TRADE-167, REQ-TRADE-168). */
@SpringBootTest
@Transactional
class TradeRouteGateTest {

  private static final String STATE = "/api/v1/trade-routes/state";
  private static final String SETTINGS = "/api/v1/trade-routes/admin/settings";
  private static final String JOBS = "/api/v1/trade-routes/admin/jobs";
  private static final String MEMBER = "ROLE_KRT_MEMBER";
  private static final String ADMIN = "ROLE_ADMIN";

  @Autowired private WebApplicationContext context;
  @Autowired private RequestMappingHandlerMapping requestMappingHandlerMapping;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void aFreshDatabaseHasTheToolOffAndEveryEndpointOfItAnswersNotFound() throws Exception {
    List<Endpoint> endpoints = gatedEndpoints();
    assertThat(endpoints)
        .contains(new Endpoint(HttpMethod.GET, "/api/v1/trade-routes/stop-overheads"));

    for (Endpoint endpoint : endpoints) {
      mockMvc
          .perform(
              request(endpoint.method(), endpoint.path())
                  .with(as(MEMBER))
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{}"))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("TRADE_ROUTES_DISABLED"));
    }
  }

  @Test
  void theStateAndTheAdminSideAnswerWhileTheToolIsOff() throws Exception {
    mockMvc
        .perform(get(STATE).with(as(MEMBER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(false))
        .andExpect(jsonPath("$.savedRouteLimit").value(50))
        .andExpect(jsonPath("$.flightHistoryLimit").value(100));
    mockMvc
        .perform(get(SETTINGS).with(as(ADMIN)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(false));
    mockMvc
        .perform(get(JOBS).with(as(ADMIN)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].job").value("uex_price_sync"));
  }

  @Test
  void anAdminSwitchesTheToolOnAndAStaleVersionIsAConflict() throws Exception {
    save(0, ADMIN).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));

    mockMvc.perform(get(STATE).with(as(MEMBER))).andExpect(jsonPath("$.enabled").value(true));
    save(0, ADMIN).andExpect(status().isConflict());
  }

  @Test
  void onlyAnAdminReachesTheSwitchAndOnlyMembersReadTheState() throws Exception {
    save(0, MEMBER).andExpect(status().isForbidden());
    mockMvc.perform(get(SETTINGS).with(as(MEMBER))).andExpect(status().isForbidden());
    mockMvc.perform(get(JOBS).with(as(MEMBER))).andExpect(status().isForbidden());
    mockMvc.perform(get(STATE).with(as("ROLE_BANK_EMPLOYEE"))).andExpect(status().isForbidden());
    mockMvc.perform(get(STATE)).andExpect(status().isUnauthorized());
  }

  @Test
  void theGeneralSettingsEndpointDoesNotFlipTheSwitchPastItsAuditEvent() throws Exception {
    mockMvc
        .perform(
            put("/api/v1/settings/traderoutes.enabled")
                .with(as(ADMIN))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\":\"true\",\"version\":0}"))
        .andExpect(status().isBadRequest());

    mockMvc.perform(get(STATE).with(as(MEMBER))).andExpect(jsonPath("$.enabled").value(false));
  }

  private ResultActions save(long version, String role) throws Exception {
    return mockMvc.perform(
        put(SETTINGS)
            .with(as(role))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"enabled\":true,\"version\":%d}".formatted(version)));
  }

  private List<Endpoint> gatedEndpoints() {
    return requestMappingHandlerMapping.getHandlerMethods().entrySet().stream()
        .filter(mapping -> TradeRouteGate.isGated(mapping.getValue().getBeanType()))
        .flatMap(mapping ->
            mapping.getKey().getMethodsCondition().getMethods().stream()
                .flatMap(method ->
                    mapping.getKey().getPatternValues().stream()
                        .map(path ->
                            new Endpoint(
                                method.asHttpMethod(),
                                path.replaceAll("\\{[^}]+}", UUID.randomUUID().toString())))))
        .toList();
  }

  private static RequestPostProcessor as(String role) {
    return jwt()
        .jwt(token -> token.subject(UUID.randomUUID().toString()))
        .authorities(new SimpleGrantedAuthority(role));
  }

  /**
   * One endpoint behind the switch.
   *
   * @param method the HTTP method
   * @param path a path that matches it
   */
  private record Endpoint(HttpMethod method, String path) {}
}
