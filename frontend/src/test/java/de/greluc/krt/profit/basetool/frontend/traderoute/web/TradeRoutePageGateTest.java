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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.SessionGateRefusalException;
import de.greluc.krt.profit.basetool.frontend.kernel.security.SessionGate;
import de.greluc.krt.profit.basetool.frontend.kernel.web.GlobalExceptionHandler;
import de.greluc.krt.profit.basetool.frontend.support.RouteToolAddresses;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteSettingsResponse;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteStateResponse;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.stereotype.Controller;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

/** What the pages of the route tool answer while it is switched off (REQ-TRADE-168). */
@SpringBootTest
class TradeRoutePageGateTest {

  private static final String STATE = "/api/v1/trade-routes/state";

  /** Stands for a controller of another domain. */
  private static final Class<?> ANOTHER_DOMAIN = Object.class;

  @Autowired private WebApplicationContext context;
  @Autowired private RequestMappingHandlerMapping requestMappingHandlerMapping;
  @Autowired private TradeRoutePageGate gate;
  @Autowired private TradeRouteFeatureState featureState;
  @Autowired private GlobalExceptionHandler exceptionHandler;
  @Autowired private List<SessionGate> sessionGates;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  @BeforeEach
  void setUp() {
    featureState.evict();
  }

  @Test
  void aLaterPageOfTheToolIsClosedWithoutNamingTheGate() throws Exception {
    toolIs(false);

    laterPage()
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTES_DISABLED"))
        .andExpect(
            jsonPath("$.message").value("Der Routenplaner ist derzeit nicht eingeschaltet."));
  }

  @Test
  void aLaterPageOfTheToolAnswersWhileItIsOn() throws Exception {
    toolIs(true);

    laterPage().andExpect(status().isOk());
  }

  @Test
  void anUnreadableSwitchIsAnOutageAndNoSwitchedOffTool() throws Exception {
    stateFailsWith(HttpStatus.SERVICE_UNAVAILABLE);

    laterPage()
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value(not("TRADE_ROUTES_DISABLED")));
  }

  @Test
  void aStateWithoutABodyIsAnOutageToo() throws Exception {
    laterPage().andExpect(status().isBadGateway());
  }

  @Test
  void aRememberedSwitchKeepsAnsweringThroughAnOutage() throws Exception {
    toolIs(true);
    laterPage().andExpect(status().isOk());
    stateFailsWith(HttpStatus.SERVICE_UNAVAILABLE);

    laterPage().andExpect(status().isOk());
  }

  @Test
  void aCallerTheBackendRefusesTheStateIsRefusedAndSeesNoOutage() throws Exception {
    stateFailsWith(HttpStatus.FORBIDDEN);

    laterPage().andExpect(status().isForbidden());
  }

  @Test
  void aSessionGatesRefusalOfTheStateLeadsToThatGatesPage() throws Exception {
    assertThat(sessionGates).isNotEmpty();
    for (SessionGate held : sessionGates) {
      stateFailsWith(
          new SessionGateRefusalException(
              "held", null, HttpStatus.FORBIDDEN.value(), held.problemCode(), null, null));

      laterPage()
          .andExpect(status().isForbidden())
          .andExpect(header().string(held.ajaxHeader(), held.pagePath()));
      laterPage(MediaType.TEXT_HTML).andExpect(redirectedUrl(held.pagePath()));
    }
  }

  @Test
  void theGateStandsBeforeTheHandlersOfTheRunningApplication() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/trade-routes");
    ServletRequestPathUtils.parseAndCache(request);

    HandlerExecutionChain chain =
        Objects.requireNonNull(requestMappingHandlerMapping.getHandler(request));

    assertThat(chain.getInterceptorList()).contains(gate);
  }

  @Test
  void noRouteToolAddressIsServedPastTheGate() {
    assertThat(
            openRouteToolPaths(
                requestMappingHandlerMapping.getHandlerMethods().entrySet().stream()
                    .flatMap(mapping ->
                        mapping.getKey().getPatternValues().stream()
                            .map(path -> new Mapping(path, mapping.getValue().getBeanType())))))
        .isEmpty();
    assertThat(
            openRouteToolPaths(
                Stream.of(
                    new Mapping("/materials", ANOTHER_DOMAIN),
                    new Mapping("/trade-routes/saved", ANOTHER_DOMAIN),
                    new Mapping("/api/proxy/trade-routes/jobs/{id}", ANOTHER_DOMAIN),
                    new Mapping("/trade-routes", LaterPage.class))))
        .containsExactly("/trade-routes/saved", "/api/proxy/trade-routes/jobs/{id}");
  }

  @Test
  void onlyTheAdminSideAndTheStateReadAreMarkedToAnswer() {
    assertThat(
            requestMappingHandlerMapping.getHandlerMethods().values().stream()
                .<Class<?>>map(handler -> handler.getBeanType())
                .filter(type -> type.isAnnotationPresent(AnswersWhileSwitchedOff.class))
                .distinct())
        .containsExactlyInAnyOrder(
            TradeRouteAdminPageController.class,
            TradeRouteAdminProxyController.class,
            TradeRouteStateProxyController.class);
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMemberCanCheckTheSwitchWhileTheToolIsOff() throws Exception {
    toolIs(false);
    readState()
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(content().string("false"));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void anAdminCanReadTheEnabledSwitch() throws Exception {
    toolIs(true);
    readState().andExpect(status().isOk()).andExpect(content().string("true"));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aStateOutageStaysAnOutage() throws Exception {
    stateFailsWith(HttpStatus.SERVICE_UNAVAILABLE);
    readState().andExpect(status().isServiceUnavailable());
  }

  @Test
  @WithMockUser(roles = "LOGISTICIAN")
  void aViewerWithoutTheRoleCannotReadTheSwitch() throws Exception {
    toolIs(true);
    readState().andExpect(status().isForbidden());
  }

  private ResultActions readState() throws Exception {
    return MockMvcBuilders.webAppContextSetup(context)
        .apply(springSecurity())
        .build()
        .perform(get("/api/proxy/trade-routes/state").accept(MediaType.APPLICATION_JSON));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void savingTheSwitchForgetsTheRememberedOne() throws Exception {
    toolIs(false);
    assertThat(featureState.isOn()).isFalse();
    toolIs(true);
    when(backendApiClient.put(any(), any(), eq(TradeRouteSettingsResponse.class)))
        .thenReturn(new TradeRouteSettingsResponse(true, 1));

    MockMvcBuilders.webAppContextSetup(context)
        .apply(springSecurity())
        .build()
        .perform(
            put("/api/proxy/trade-routes/admin/settings")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"version\":0}"))
        .andExpect(status().isOk());

    assertThat(featureState.enabled()).isTrue();
  }

  private void toolIs(boolean on) {
    when(backendApiClient.get(STATE, TradeRouteStateResponse.class))
        .thenReturn(new TradeRouteStateResponse(on, 50, 100));
  }

  private void stateFailsWith(HttpStatus status) {
    stateFailsWith(new BackendServiceException("refused", null, status.value()));
  }

  private void stateFailsWith(BackendServiceException failure) {
    doThrow(failure).when(backendApiClient).get(STATE, TradeRouteStateResponse.class);
  }

  private ResultActions laterPage() throws Exception {
    return laterPage(MediaType.APPLICATION_JSON);
  }

  private ResultActions laterPage(MediaType accepted) throws Exception {
    MockMvc pages =
        MockMvcBuilders.standaloneSetup(new LaterPage())
            .setControllerAdvice(exceptionHandler)
            .addInterceptors(gate)
            .build();
    return pages.perform(get("/trade-routes").locale(Locale.GERMAN).accept(accepted));
  }

  private static List<String> openRouteToolPaths(Stream<Mapping> mappings) {
    return mappings
        .filter(mapping -> RouteToolAddresses.contains(mapping.path()))
        .filter(mapping -> !TradeRoutePageGate.isGated(mapping.controller()))
        .filter(mapping -> !mapping.controller().isAnnotationPresent(AnswersWhileSwitchedOff.class))
        .map(Mapping::path)
        .toList();
  }

  /**
   * One mapped path.
   *
   * @param path the path pattern
   * @param controller the class that serves it
   */
  private record Mapping(String path, Class<?> controller) {}

  /** A page of the tool that names no gate; the component scan skips an inner class. */
  @Controller
  private final class LaterPage {

    /**
     * Answers with a body.
     *
     * @return the body
     */
    @GetMapping("/trade-routes")
    @ResponseBody
    String planner() {
      return "{}";
    }
  }
}
