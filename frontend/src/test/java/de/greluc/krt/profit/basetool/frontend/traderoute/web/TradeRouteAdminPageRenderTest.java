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

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyClass;
import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeDataJob;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteSettingsResponse;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteSettingsUpdateRequest;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The admin page „Handelsrouten" and its save (REQ-TRADE-167). */
@SpringBootTest
class TradeRouteAdminPageRenderTest {

  private static final String PAGE = "/admin/trade-routes";
  private static final String SAVE = "/api/proxy/trade-routes/admin/settings";
  private static final String BACKEND_SETTINGS = "/api/v1/trade-routes/admin/settings";
  private static final Instant STARTED = Instant.parse("2954-06-15T12:00:00Z");

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(backendApiClient.get(eq("/api/v1/trade-routes/admin/jobs"), anyTypeRef()))
        .thenReturn(
            List.of(
                new TradeDataJob("uex_price_sync", 3_600, true, STARTED, STARTED, "PARTIAL", 2_120),
                new TradeDataJob(
                    "uex_price_range_sync", 21_600, true, STARTED, STARTED, "SUCCESS", 1_894),
                new TradeDataJob("uex_distance_sync", 0, false, null, null, null, 0),
                new TradeDataJob(
                    "uex_jump_point_sync", 86_400, true, STARTED, STARTED, "FAILED", 0),
                new TradeDataJob(
                    "stop_rating_cleanup", 86_400, true, STARTED, STARTED, "SUCCESS", 7),
                new TradeDataJob(
                    "traderoute_flight_cleanup", 86_400, true, STARTED, STARTED, "SUCCESS", 9)));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void thePageShowsTheSwitchItsVersionAndTheCurrentState() throws Exception {
    stored(true);
    String on = page();
    assertThat(tag(on, "trade-route-state"))
        .contains("data-version=\"4\"")
        .contains("data-enabled=\"true\"");
    assertThat(tag(on, "trade-route-enabled")).contains("checked");
    assertThat(tag(on, "trade-route-state-on")).doesNotContain("hidden");
    assertThat(tag(on, "trade-route-state-off")).contains("hidden");
    assertThat(on)
        .contains("krtRouteWaitI18n", "Versuche es in {0} s noch einmal.")
        .doesNotContain("??");

    stored(false);
    String off = page();
    assertThat(tag(off, "trade-route-state")).contains("data-enabled=\"false\"");
    assertThat(tag(off, "trade-route-enabled")).doesNotContain("checked");
    assertThat(tag(off, "trade-route-state-on")).contains("hidden");
    assertThat(tag(off, "trade-route-state-off")).doesNotContain("hidden");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theDataJobsShowIntervalStatusLastRunAndResult() throws Exception {
    stored(false);

    String page = page();

    assertThat(page).containsOnlyOnce(" id=\"trade-route-jobs\"");
    assertThat(row(page, "uex_price_sync"))
        .contains("Rohstoffpreise")
        .contains("alle 60 Minuten")
        .contains("Aktiv")
        .contains("2954-06-15T12:00:00Z")
        .contains("Teilweise \u00fcbernommen")
        .contains("2.120 gespeichert");
    assertThat(row(page, "uex_price_range_sync"))
        .contains("Preisspannen")
        .contains("alle 6 Stunden")
        .contains("1.894 gespeichert");
    assertThat(row(page, "uex_distance_sync"))
        .contains("Entfernungen")
        .contains("Abgeschaltet")
        .contains("Noch kein Lauf")
        .doesNotContain("Minuten")
        .doesNotContain("Stunden");
    assertThat(row(page, "uex_jump_point_sync"))
        .contains("Fehlgeschlagen")
        .doesNotContain("chip--data")
        .doesNotContain("0 gespeichert");
    assertThat(row(page, "stop_rating_cleanup"))
        .contains("Abgelaufene Bewertungen l\u00f6schen")
        .contains("alle 24 Stunden")
        .contains("Erfolgreich")
        .contains("7 gel\u00f6scht");
    assertThat(row(page, "traderoute_flight_cleanup"))
        .contains("Alte Fl\u00fcge aufr\u00e4umen")
        .contains("9 aufger\u00e4umt");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aFinishedRunReloadsTheDataJobsAlone() throws Exception {
    String fragment =
        mockMvc
            .perform(get(PAGE).param("fragment", "jobs").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(fragment)
        .doesNotContain("trade-route-settings-form")
        .doesNotContain("<main")
        .doesNotContain(" id=\"trade-route-jobs\"");
    assertThat(row(fragment, "uex_price_sync")).contains("Rohstoffpreise");
    verify(backendApiClient, never()).get(eq(BACKEND_SETTINGS), anyClass());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aFlipByAnotherAdminReloadsTheStoredSwitchAlone() throws Exception {
    stored(true);

    String fragment =
        mockMvc
            .perform(get(PAGE).param("fragment", "state").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(tag(fragment, "trade-route-state"))
        .contains("data-version=\"4\"")
        .contains("data-enabled=\"true\"");
    assertThat(tag(fragment, "trade-route-state-off")).contains("hidden");
    assertThat(fragment)
        .doesNotContain("id=\"trade-route-switch\"")
        .doesNotContain("trade-route-enabled")
        .doesNotContain("data-job=");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aRefusalOfTheSwitchedOffToolShowsSignalLostAndTheWayBack() throws Exception {
    when(backendApiClient.get(eq(BACKEND_SETTINGS), anyClass()))
        .thenThrow(
            new BackendServiceException(
                "off", null, 404, "TRADE_ROUTES_DISABLED", null, List.of(), null));

    String page =
        mockMvc
            .perform(get(PAGE).locale(Locale.GERMAN).accept(MediaType.TEXT_HTML))
            .andExpect(status().isNotFound())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(page)
        .contains("<title>Signal verloren - ")
        .containsPattern("class=\"error-title\">Signal verloren<")
        .contains("Der Routenplaner ist derzeit nicht eingeschaltet.")
        .contains("Zur\u00fcck zur Basis")
        .doesNotContain("Systemst\u00f6rung");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aSaveEchoesTheVersionAndReturnsTheNewOne() throws Exception {
    when(backendApiClient.put(
            BACKEND_SETTINGS,
            new TradeRouteSettingsUpdateRequest(true, 4L),
            TradeRouteSettingsResponse.class))
        .thenReturn(new TradeRouteSettingsResponse(true, 5));

    mockMvc
        .perform(
            put(SAVE)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"version\":4}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(5));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theStoredSwitchIsReadAndNeverKeptByTheBrowser() throws Exception {
    stored(true);

    mockMvc
        .perform(get(SAVE))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.version").value(4));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMemberReachesNeitherThePageNorTheSave() throws Exception {
    mockMvc.perform(get(PAGE)).andExpect(status().isForbidden());
    mockMvc.perform(get(SAVE)).andExpect(status().isForbidden());
    mockMvc
        .perform(
            put(SAVE)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"version\":4}"))
        .andExpect(status().isForbidden());

    verify(backendApiClient, never()).put(eq(BACKEND_SETTINGS), any(), anyClass());
  }

  private void stored(boolean enabled) {
    when(backendApiClient.get(eq(BACKEND_SETTINGS), anyClass()))
        .thenReturn(new TradeRouteSettingsResponse(enabled, 4));
  }

  private String page() throws Exception {
    return mockMvc
        .perform(get(PAGE).locale(Locale.GERMAN))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private static String tag(String html, String id) {
    return found(html, "<[^>]*id=\"" + id + "\"[^>]*>");
  }

  private static String row(String html, String job) {
    return found(html, "(?s)<tr data-job=\"" + job + "\">.*?</tr>");
  }

  private static String found(String html, String pattern) {
    Matcher matcher = Pattern.compile(pattern).matcher(html);
    assertThat(matcher.find()).as(pattern).isTrue();
    return matcher.group();
  }
}
