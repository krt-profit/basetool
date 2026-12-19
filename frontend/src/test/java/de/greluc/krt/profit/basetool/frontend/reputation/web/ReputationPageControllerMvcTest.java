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

package de.greluc.krt.profit.basetool.frontend.reputation.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationEntryDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationFactionDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationResponse;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationScopeDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationSetRequest;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationStandingDto;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * MVC test of „Mein Ruf" (REQ-REP-006): {@link ReputationPageController} renders one band per
 * faction with its progress and one field per scope with its standing picker, update time and step
 * meter, filters by search and segment, swaps the list in place, joins the member's live-sync room
 * and renders a failed read as an error; {@link ReputationRelayController} relays a set and a clear
 * for the caller and the backend's refusals.
 */
@SpringBootTest
class ReputationPageControllerMvcTest {

  private static final UUID MEMBER = UUID.fromString("5e5e5e5e-0000-4000-8000-000000000011");
  private static final String OWN = "/api/v1/reputation/me";
  private static final String OWN_SCOPE = OWN + "/factions/{factionId}/scopes/{scopeId}";

  private static final UUID CRUSADER = UUID.fromString("fac70000-0000-4000-8000-000000000001");
  private static final UUID SECURITY = UUID.fromString("5c0e0000-0000-4000-8000-000000000001");
  private static final UUID HAULING = UUID.fromString("5c0e0000-0000-4000-8000-000000000002");
  private static final MemberReputationStandingDto NEUTRAL =
      new MemberReputationStandingDto(
          UUID.fromString("57a0d000-0000-4000-8000-000000000001"), "Neutral", null, false);
  private static final MemberReputationStandingDto TRUSTED =
      new MemberReputationStandingDto(
          UUID.fromString("57a0d000-0000-4000-8000-000000000002"), "Trusted", null, true);

  private static final MemberReputationResponse RESPONSE =
      new MemberReputationResponse(
          List.of(
              new MemberReputationFactionDto(
                  CRUSADER,
                  "Crusader Security",
                  null,
                  List.of(
                      new MemberReputationScopeDto(
                          SECURITY,
                          "Security",
                          null,
                          List.of(NEUTRAL, TRUSTED),
                          new MemberReputationEntryDto(
                              TRUSTED.id(), 3L, Instant.parse("2026-12-14T17:30:00Z"))),
                      new MemberReputationScopeDto(
                          HAULING, "Hauling", null, List.of(NEUTRAL, TRUSTED), null)))));

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  /** The member signed in through the identity provider, with the member's id as subject. */
  private static RequestPostProcessor member() {
    return oidcLogin().idToken(token -> token.subject(MEMBER.toString()));
  }

  /**
   * Renders the page for the member and returns its markup.
   *
   * @return the rendered page
   * @throws Exception if the request fails
   */
  private String renderPage() throws Exception {
    return mockMvc
        .perform(get("/reputation").with(member()))
        .andExpect(status().isOk())
        .andExpect(view().name("reputation/reputation"))
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  void everyFactionIsABandOfItsScopesWithPickerTimeMeterAndProgress() throws Exception {
    when(backendApiClient.get(OWN, MemberReputationResponse.class)).thenReturn(RESPONSE);

    String html = renderPage();

    assertThat(html)
        .contains("<h1>Ruf</h1>")
        .contains("data-testid=\"reputation-tab-mine\" aria-current=\"page\"")
        .contains("data-live-sync-topic=\"reputation:" + MEMBER + "\"")
        .contains("data-list-url=\"/reputation\"")
        .contains("data-list-count-for=\"reputation-results\"")
        .containsOnlyOnce("data-testid=\"reputation-band\"")
        .contains(
            "<h2 class=\"group-band__name\" id=\"reputation-faction-"
                + CRUSADER
                + "\">Crusader Security</h2>")
        .containsPattern("title=\"1 von 2 Bereichen erfasst\">1 / 2 erfasst<")
        .contains(
            "<label class=\"band-block__label\" for=\"reputation-standing-"
                + CRUSADER
                + "-"
                + SECURITY
                + "\">Security</label>")
        .contains("title=\"Aktualisiert am 14.12.2026 18:30\"")
        .containsOnlyOnce("class=\"step-meter\"")
        .contains("aria-label=\"Stufe 2 von 2\"")
        .contains("class=\"reputation-standing select--placeholder\"")
        .containsPattern(
            "data-faction-id=\""
                + CRUSADER
                + "\" data-scope-id=\""
                + SECURITY
                + "\" data-version=\"3\"")
        .containsPattern("data-faction-id=\"" + CRUSADER + "\" data-scope-id=\"" + HAULING + "\">")
        .contains("aria-label=\"Rufstufe bei Crusader Security – Security\"")
        .containsPattern("value=\"" + TRUSTED.id() + "\"\\s+selected=\"selected\">Trusted<")
        .contains(">Nicht erfasst<")
        .contains("datetime=\"2026-12-14T17:30:00Z\"")
        .contains("14.12.2026 18:30")
        .contains("data-recorded=\"1\"")
        .contains("data-open=\"1\"")
        .contains("/js/reputation/reputation.js")
        .contains("/css/pages/reputation/reputation.css")
        .doesNotContain("data-testid=\"empty-state\"")
        .doesNotContain("??reputation");
  }

  @Test
  void theSearchAndTheSegmentNarrowTheListFragment() throws Exception {
    when(backendApiClient.get(OWN, MemberReputationResponse.class)).thenReturn(RESPONSE);

    String html =
        mockMvc
            .perform(
                get("/reputation")
                    .param("fragment", "results")
                    .param("search", "crusader")
                    .param("state", "OPEN")
                    .with(member()))
            .andExpect(status().isOk())
            .andExpect(view().name("reputation/fragments/standings :: results"))
            .andExpect(model().attribute("search", "crusader"))
            .andExpect(model().attribute("state", "OPEN"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-scope-id=\"" + HAULING + "\"")
        .doesNotContain("data-scope-id=\"" + SECURITY + "\"")
        .contains("data-list-total=\"1\"")
        .doesNotContain("reputation-filter-form")
        .doesNotContain("<h1>");
  }

  @Test
  void aSearchWithoutMatchesOffersToClearTheFilter() throws Exception {
    when(backendApiClient.get(OWN, MemberReputationResponse.class)).thenReturn(RESPONSE);

    assertThat(
            mockMvc
                .perform(get("/reputation").param("search", "Vanduul").with(member()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .contains("Keine Treffer für diese Suche.")
        .containsPattern("href=\"/reputation\"[^>]*data-testid=\"empty-state-action\"")
        .doesNotContain("data-testid=\"reputation-row\"");
  }

  @Test
  void aCatalogueWithoutFactionsShowsTheEmptyState() throws Exception {
    when(backendApiClient.get(OWN, MemberReputationResponse.class))
        .thenReturn(new MemberReputationResponse(List.of()));

    assertThat(renderPage())
        .contains("Noch keine Fraktionen")
        .doesNotContain("data-testid=\"empty-state-action\"");
  }

  @Test
  void anUnreadableListRendersAnError() throws Exception {
    when(backendApiClient.get(OWN, MemberReputationResponse.class))
        .thenThrow(new BackendServiceException("backend down", null, 503));

    assertThat(renderPage())
        .contains("data-testid=\"reputation-load-error\"")
        .contains("Der Ruf konnte nicht geladen werden.")
        .doesNotContain("Noch keine Fraktionen");
  }

  @Test
  void aSetIsRelayedForTheCallerAndAnswersTheStoredStanding() throws Exception {
    when(backendApiClient.put(
            OWN_SCOPE,
            new MemberReputationSetRequest(TRUSTED.id(), 3L),
            MemberReputationEntryDto.class,
            CRUSADER,
            SECURITY))
        .thenReturn(
            new MemberReputationEntryDto(TRUSTED.id(), 4L, Instant.parse("2026-12-14T18:00:00Z")));

    mockMvc
        .perform(
            put("/reputation/factions/" + CRUSADER + "/scopes/" + SECURITY)
                .header("X-Requested-With", "XMLHttpRequest")
                .with(member())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"standingId\":\"" + TRUSTED.id() + "\",\"version\":3}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(4))
        .andExpect(jsonPath("$.standingId").value(TRUSTED.id().toString()));
  }

  @Test
  void aClearIsRelayedWithTheVersionTheListShowed() throws Exception {
    mockMvc
        .perform(
            delete("/reputation/factions/" + CRUSADER + "/scopes/" + SECURITY)
                .param("version", "3")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(member())
                .with(csrf()))
        .andExpect(status().isNoContent());

    verify(backendApiClient)
        .delete(OWN_SCOPE + "?version={version}", Void.class, CRUSADER, SECURITY, 3L);
  }

  @Test
  void aStaleVersionComesBackAsTheBackendsConflict() throws Exception {
    when(backendApiClient.put(
            eq(OWN_SCOPE), any(), eq(MemberReputationEntryDto.class), eq(CRUSADER), eq(HAULING)))
        .thenThrow(
            new BackendServiceException(
                "refused",
                null,
                409,
                "OPTIMISTIC_LOCK",
                null,
                List.of(),
                "Die Daten wurden zwischenzeitlich geändert."));

    mockMvc
        .perform(
            put("/reputation/factions/" + CRUSADER + "/scopes/" + HAULING)
                .header("X-Requested-With", "XMLHttpRequest")
                .with(member())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"standingId\":\"" + NEUTRAL.id() + "\",\"version\":null}"))
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));
  }
}
