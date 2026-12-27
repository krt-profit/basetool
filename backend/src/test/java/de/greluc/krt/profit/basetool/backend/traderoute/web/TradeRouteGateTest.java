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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import org.springframework.http.HttpStatus;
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

  private static final String ID = "\"5c1e7a2b-3d4f-4a6b-8c9d-0e1f2a3b4c5d\"";
  private static final String BASE = "{\"jobId\":" + ID + ",\"routeIndex\":0}";
  private static final String EDIT = "\"edit\":{\"base\":" + BASE + "}";
  private static final String COUNTER = "{\"routeCounter\":0}";
  private static final String PLACE = "{\"scale\":\"DANGER\",\"placeId\":" + ID + "}";

  /** Valid bodies by the end of the address of the endpoint that takes them; the longest counts. */
  private static final Map<String, String> VALID_BODIES =
      Map.ofEntries(
          Map.entry("/jobs/search", "{\"ships\":[{\"shipTypeId\":" + ID + "}]}"),
          Map.entry("/jobs/replan", "{" + EDIT + "}"),
          Map.entry("/jobs/optimise", "{" + EDIT + "}"),
          Map.entry("/jobs/candidates", "{" + EDIT + ",\"position\":0}"),
          Map.entry("/jobs/alternatives", "{" + EDIT + ",\"stop\":0}"),
          Map.entry("/ratings", "{\"object\":" + PLACE + ",\"value\":1}"),
          Map.entry("/ratings/reset", PLACE),
          Map.entry("/saved", "{\"source\":" + BASE + ",\"name\":\"Tour\"}"),
          Map.entry("/label", "{\"name\":\"Tour\",\"labelVersion\":0}"),
          Map.entry("/content", "{\"source\":" + BASE + ",\"contentVersion\":0}"),
          Map.entry("/shared", "{\"source\":" + BASE + ",\"name\":\"Tour\"}"),
          Map.entry(
              "/unit",
              "{\"owningOrgUnitId\":" + ID + ",\"source\":" + BASE + ",\"name\":\"Tour\"}"),
          Map.entry(
              "/{id}/trade-routes",
              "{\"routesVersion\":0,\"source\":" + BASE + ",\"name\":\"Tour\"}"),
          Map.entry("/order", "{\"routesVersion\":0,\"routeIds\":[]}"),
          Map.entry("/trade-routes/search", "{\"fleet\":[{\"unitId\":" + ID + "}]}"),
          Map.entry("/{id}/flight", "{\"startId\":" + ID + "}"),
          Map.entry(
              "/trade-routes/flight",
              "{\"startId\":" + ID + ",\"jobId\":" + ID + ",\"routeIndex\":0}"),
          Map.entry("/position", "{\"fromStep\":0,\"toStep\":1,\"stepCounter\":0}"),
          Map.entry("/loading-jobs/{id}", "{\"ticked\":true,\"version\":0}"),
          Map.entry("/marks", "{\"marks\":[],\"routeCounter\":0}"),
          Map.entry("/undo", COUNTER),
          Map.entry("/redo", COUNTER),
          Map.entry("/ships", COUNTER),
          Map.entry("/finish", COUNTER),
          Map.entry("/abandon", COUNTER),
          Map.entry("/save", "{\"name\":\"Tour\"}"),
          Map.entry(
              "/stop-overheads", "{\"version\":0,\"stopOverheads\":{},\"convoySurcharges\":{}}"));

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
        .contains(new Endpoint(HttpMethod.GET, "/api/v1/trade-routes/stop-overheads"))
        .extracting(Endpoint::path)
        .anyMatch(path -> path.startsWith("/api/v1/operations/"));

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
    long version = StoredSwitch.version(mockMvc);
    save(version, ADMIN)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(version + 1));

    mockMvc.perform(get(STATE).with(as(MEMBER))).andExpect(jsonPath("$.enabled").value(true));
    save(version, ADMIN).andExpect(status().isConflict());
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
            assertThat(isGuarded(gateOf(mapping.handler())) || asksTheExchange(mapping))
                .as(mapping.toString())
                .isTrue());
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
  void anAccountWithBankRolesOnlyIsRefusedEveryReadAndWrite() throws Exception {
    save(StoredSwitch.version(mockMvc), ADMIN).andExpect(status().isOk());
    List<Endpoint> endpoints = gatedEndpoints();
    assertThat(endpoints)
        .extracting(Endpoint::method)
        .contains(HttpMethod.GET, HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE);

    Map<Endpoint, Integer> passed = new LinkedHashMap<>();
    for (Endpoint endpoint : endpoints) {
      int status =
          mockMvc
              .perform(
                  request(endpoint.method(), endpoint.path())
                      .with(as("ROLE_BANK_EMPLOYEE", "ROLE_BANK_MANAGEMENT"))
                      .with(csrf())
                      .param("contentVersion", "0")
                      .param("routesVersion", "0")
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(validBody(endpoint)))
              .andReturn()
              .getResponse()
              .getStatus();
      if (status != HttpStatus.FORBIDDEN.value()) {
        passed.put(endpoint, status);
      }
    }

    assertThat(passed).isEmpty();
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

  /** A body that passes the validation, which answers 400 before the access rule is asked. */
  private static String validBody(Endpoint endpoint) {
    String path = endpoint.path().replaceAll("/[0-9a-f-]{36}(?=/|$)", "/{id}");
    return VALID_BODIES.entrySet().stream()
        .filter(body -> path.endsWith(body.getKey()))
        .max(Comparator.comparingInt(body -> body.getKey().length()))
        .map(Map.Entry::getValue)
        .orElse("{}");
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

  /**
   * Whether an endpoint of the exchange's family asks the exchange's gate, which checks the switch
   * and the member's roles; {@code ExchangeTradeRouteGateTest} asks each of them.
   */
  private static boolean asksTheExchange(Mapping mapping) {
    String gate = gateOf(mapping.handler());
    return mapping.path().startsWith("/api/v1/exchange/trade-routes/")
        && !gate.isEmpty()
        && conjunctsOf(gate).stream().anyMatch(rule -> rule.startsWith("@exchangeGate.allows("));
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

  /** The paths of the route tool that no gate and no open mark covers. */
  private static List<String> openRouteToolPaths(Stream<Mapping> mappings) {
    return mappings
        .filter(Mapping::isOfTheTool)
        .filter(mapping -> !TradeRouteGate.isGated(mapping.controller()))
        .filter(mapping -> !asksTheExchange(mapping))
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
