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

import de.greluc.krt.profit.basetool.backend.support.AnotherModule;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.expression.spel.SpelNode;
import org.springframework.expression.spel.ast.OpAnd;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.method.HandlerMethod;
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
  private static final Set<String> GATES =
      Set.of(conjunctsOf("hasAnyRole('KRT_MEMBER','ADMIN')").getFirst(), "hasRole('ADMIN')");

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
  void noEndpointOfTheToolIsOpenByItsPlaceInTheCode() {
    assertThat(openRouteToolPaths(mappings())).isEmpty();
    assertThat(
            openRouteToolPaths(
                Stream.of(
                    planted("/api/v1/materials", "other"),
                    planted("/api/v1/trade-routes/saved", "other"),
                    planted("/api/v1/exchange/trade-routes/{id}", "other"),
                    planted("/api/v1/stop-ratings", "other"),
                    planted("/api/v1/missions/{id}/routes/{routeId}", "other"),
                    planted("/api/v1/missions/{id}/plan", "answersWithARoute"),
                    planted("/api/v1/missions/{id}/plan", "takesARoute"))))
        .containsExactly(
            "/api/v1/trade-routes/saved",
            "/api/v1/exchange/trade-routes/{id}",
            "/api/v1/stop-ratings",
            "/api/v1/missions/{id}/routes/{routeId}",
            "/api/v1/missions/{id}/plan",
            "/api/v1/missions/{id}/plan");
  }

  @Test
  void onlyTheStateAndTheAdminSideAreMarkedToAnswer() {
    assertThat(
            mappings()
                .<Class<?>>map(Mapping::controller)
                .filter(controller -> controller.isAnnotationPresent(AnswersWhileSwitchedOff.class))
                .distinct())
        .containsExactlyInAnyOrder(
            TradeRouteStateController.class, TradeRouteAdminController.class);
  }

  @Test
  void theStateAndTheAdminSideAnswerWhileTheToolIsOff() throws Exception {
    mockMvc
        .perform(get(STATE).with(as(MEMBER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(false));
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
  void everyEndpointOfTheToolAsksForAMemberOrAnAdmin() {
    List<Mapping> tool = mappings().filter(Mapping::isOfTheTool).toList();

    assertThat(tool)
        .extracting(Mapping::path)
        .contains(STATE, SETTINGS, "/api/v1/trade-routes/jobs/search");
    assertThat(tool)
        .allSatisfy(mapping ->
            assertThat(isGuarded(gateOf(mapping.handler()))).as(mapping.toString()).isTrue());
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = ';',
      value = {
        "true; hasAnyRole('KRT_MEMBER','ADMIN')",
        "true; hasRole('ADMIN')",
        "true; hasAnyRole('KRT_MEMBER', 'ADMIN') and (@a.x() or @b.y())",
        "true; @a.x() and hasAnyRole('KRT_MEMBER','ADMIN')",
        "false; hasAnyRole('KRT_MEMBER','ADMIN') and @a.x() or @b.y()",
        "false; hasAnyRole('KRT_MEMBER','ADMIN','BANK_EMPLOYEE')",
        "false; isAuthenticated()",
        "false; ''"
      })
  void aGateHoldsOnlyWhenNothingPassesBesideTheMemberRole(boolean guarded, String gate) {
    assertThat(isGuarded(gate)).isEqualTo(guarded);
  }

  @Test
  void anAccountWithBankRolesOnlyIsRefusedEveryRead() throws Exception {
    save(0, ADMIN).andExpect(status().isOk());

    for (Endpoint endpoint : gatedEndpoints()) {
      if (endpoint.method() == HttpMethod.GET) {
        mockMvc
            .perform(get(endpoint.path()).with(as("ROLE_BANK_EMPLOYEE", "ROLE_BANK_MANAGEMENT")))
            .andExpect(status().isForbidden());
      }
    }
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

  private Stream<Mapping> mappings() {
    return requestMappingHandlerMapping.getHandlerMethods().entrySet().stream()
        .flatMap(mapping ->
            mapping.getKey().getPatternValues().stream()
                .map(path -> new Mapping(path, mapping.getValue())));
  }

  private static Mapping planted(String path, String handler) {
    return new Mapping(
        path,
        new HandlerMethod(
            new AnotherModule(),
            Objects.requireNonNull(
                ReflectionUtils.findMethod(AnotherModule.class, handler, (Class<?>[]) null))));
  }

  /** Whether an access rule lets nobody pass without the member or the admin role. */
  private static boolean isGuarded(String gate) {
    return !gate.isEmpty() && conjunctsOf(gate).stream().anyMatch(GATES::contains);
  }

  private static List<String> conjunctsOf(String gate) {
    return conjunctsOf(new SpelExpressionParser().parseRaw(gate).getAST()).toList();
  }

  private static Stream<String> conjunctsOf(SpelNode node) {
    return node instanceof OpAnd
        ? IntStream.range(0, node.getChildCount())
            .mapToObj(node::getChild)
            .flatMap(TradeRouteGateTest::conjunctsOf)
        : Stream.of(node.toStringAST());
  }

  /** The access rule of a handler: its own, else that of its controller. */
  private static String gateOf(HandlerMethod handler) {
    return Stream.of(handler.getMethod(), handler.getBeanType())
        .map(element -> AnnotatedElementUtils.findMergedAnnotation(element, PreAuthorize.class))
        .filter(Objects::nonNull)
        .findFirst()
        .map(PreAuthorize::value)
        .orElse("");
  }

  /** The paths of the route tool that neither the gate nor the open mark covers. */
  private static List<String> openRouteToolPaths(Stream<Mapping> mappings) {
    return mappings
        .filter(Mapping::isOfTheTool)
        .filter(mapping -> !TradeRouteGate.isGated(mapping.controller()))
        .filter(mapping -> !mapping.controller().isAnnotationPresent(AnswersWhileSwitchedOff.class))
        .map(Mapping::path)
        .toList();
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

  private static RequestPostProcessor as(String... roles) {
    return jwt()
        .jwt(token -> token.subject(UUID.randomUUID().toString()))
        .authorities(AuthorityUtils.createAuthorityList(roles));
  }

  /**
   * One endpoint behind the switch.
   *
   * @param method the HTTP method
   * @param path a path that matches it
   */
  private record Endpoint(HttpMethod method, String path) {}

  /**
   * One mapped path.
   *
   * @param path the path pattern
   * @param handler the method that serves it
   */
  private record Mapping(String path, HandlerMethod handler) {

    private Class<?> controller() {
      return handler.getBeanType();
    }

    private boolean isOfTheTool() {
      return RouteToolEndpoints.contains(path, controller(), handler.getMethod());
    }
  }
}
