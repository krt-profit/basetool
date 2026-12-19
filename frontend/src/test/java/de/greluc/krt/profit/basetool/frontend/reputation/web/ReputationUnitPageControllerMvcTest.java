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
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationStandingDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.ReputationUnitFactionDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.ReputationUnitHolderDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.ReputationUnitOverviewResponse;
import de.greluc.krt.profit.basetool.frontend.reputation.model.ReputationUnitScopeDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.ReputationUnitStandingDto;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * MVC test of the reputation page's tab „Org-Einheit" (REQ-REP-007): {@link
 * ReputationUnitPageController} renders one band per faction, in it one block per scope with one
 * line per held standing, its count, step meter and holders, folds the holders past the fourth
 * behind „+ n weitere", offers the filters with each scope's ladder, swaps the narrowed list in
 * place, joins the global unit room and renders a failed read as an error.
 */
@SpringBootTest
class ReputationUnitPageControllerMvcTest {

  private static final String UNITS = "/api/v1/reputation/units/overview";

  private static final UUID CRUSADER = UUID.fromString("fac70000-0000-4000-8000-000000000001");
  private static final UUID SECURITY = UUID.fromString("5c0e0000-0000-4000-8000-000000000001");
  private static final UUID HAULING = UUID.fromString("5c0e0000-0000-4000-8000-000000000002");
  private static final MemberReputationStandingDto NEUTRAL =
      new MemberReputationStandingDto(
          UUID.fromString("57a0d000-0000-4000-8000-000000000001"), "Neutral", null, false);
  private static final MemberReputationStandingDto TRUSTED =
      new MemberReputationStandingDto(
          UUID.fromString("57a0d000-0000-4000-8000-000000000002"), "Trusted", null, true);

  private static final ReputationUnitOverviewResponse RESPONSE =
      new ReputationUnitOverviewResponse(
          List.of(
              new ReputationUnitFactionDto(
                  CRUSADER,
                  "Crusader Security",
                  null,
                  List.of(
                      new ReputationUnitScopeDto(
                          SECURITY,
                          "Security",
                          null,
                          List.of(
                              step(NEUTRAL, "Zed"),
                              step(TRUSTED, "Ada", "Bob", "Cy", "Dee", "Eve", "Fay"))),
                      new ReputationUnitScopeDto(
                          HAULING, "Hauling", null, List.of(step(NEUTRAL), step(TRUSTED)))))));

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  /**
   * Builds one step of a ladder with its holders.
   *
   * @param standing the standing
   * @param holders the holders' names
   * @return the step
   */
  private static ReputationUnitStandingDto step(
      MemberReputationStandingDto standing, String... holders) {
    return new ReputationUnitStandingDto(
        standing,
        List.of(holders).stream().map(name -> new ReputationUnitHolderDto(name, true)).toList());
  }

  /** A signed-in member. */
  private static RequestPostProcessor member() {
    return oidcLogin().idToken(token -> token.subject("5e5e5e5e-0000-4000-8000-000000000011"));
  }

  /**
   * Renders the tab for the member and returns its markup.
   *
   * @return the rendered page
   * @throws Exception if the request fails
   */
  private String renderPage() throws Exception {
    return mockMvc
        .perform(get("/reputation/unit").with(member()))
        .andExpect(status().isOk())
        .andExpect(view().name("reputation/unit"))
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  void everyHeldStandingIsALineOfItsFactionAndScopeWithCountMeterHoldersAndTheUnitRoom()
      throws Exception {
    when(backendApiClient.get(UNITS, ReputationUnitOverviewResponse.class)).thenReturn(RESPONSE);

    String html = renderPage();

    assertThat(html)
        .contains("<h1>Ruf</h1>")
        .contains("data-testid=\"reputation-tab-unit\"")
        .containsPattern("href=\"/reputation\"[^>]*data-testid=\"reputation-tab-mine\"")
        .contains("data-testid=\"reputation-tab-unit\" aria-current=\"page\"")
        .contains("data-live-sync-topic=\"reputation-units\"")
        .contains("data-list-url=\"/reputation/unit\"")
        .contains("data-list-count-for=\"reputation-unit-results\"")
        .contains("data-list-total=\"1\"")
        .containsOnlyOnce("data-testid=\"reputation-unit-band\"")
        .containsOnlyOnce("data-testid=\"reputation-unit-block\"")
        .contains(">Crusader Security</h2>")
        .contains(
            "<span class=\"band-block__label\" id=\"reputation-unit-scope-"
                + CRUSADER
                + "-"
                + SECURITY
                + "\">Security</span>")
        .contains("title=\"6 Mitglieder\"")
        .contains("<span class=\"visually-hidden\">Mitglieder: </span>6</span>")
        .contains("aria-label=\"Stufe 2 von 2\"")
        .contains("aria-label=\"Stufe 1 von 2\"")
        .containsPattern(
            "data-faction-id=\""
                + CRUSADER
                + "\"\\s+data-scope-id=\""
                + SECURITY
                + "\"\\s+data-standing-id=\""
                + TRUSTED.id()
                + "\"")
        .contains(">6</span>")
        .contains("<span class=\"chip\">Dee</span>")
        .contains("+ 2 weitere")
        .contains("<span class=\"chip\">Fay</span>")
        .containsPattern(
            "aria-controls=\"reputation-unit-more-" + CRUSADER + "-" + TRUSTED.id() + "\"")
        .containsPattern(
            "class=\"chip-line\" hidden\\s+id=\"reputation-unit-more-"
                + CRUSADER
                + "-"
                + TRUSTED.id()
                + "\"")
        .contains("data-standing-id=\"" + NEUTRAL.id() + "\"")
        .containsPattern("<template data-ladder-for=\"" + SECURITY + "\"\\s*>")
        .contains("/js/reputation/reputation-unit.js")
        .contains("/css/pages/reputation/reputation.css")
        .doesNotContain("data-testid=\"empty-state\"")
        .doesNotContain("??reputation");
    assertThat(html.split("data-testid=\"reputation-unit-more-row\"", -1)).hasSize(2);
  }

  @Test
  void aSharerFromOutsideTheUnitIsMarkedAsNoUnitMember() throws Exception {
    when(backendApiClient.get(UNITS, ReputationUnitOverviewResponse.class))
        .thenReturn(
            new ReputationUnitOverviewResponse(
                List.of(
                    new ReputationUnitFactionDto(
                        CRUSADER,
                        "Crusader Security",
                        null,
                        List.of(
                            new ReputationUnitScopeDto(
                                SECURITY,
                                "Security",
                                null,
                                List.of(
                                    new ReputationUnitStandingDto(
                                        NEUTRAL,
                                        List.of(
                                            new ReputationUnitHolderDto("Ada", true),
                                            new ReputationUnitHolderDto("Zoe", false))))))))));

    assertThat(renderPage())
        .contains("<span class=\"chip\">Ada</span>")
        .containsPattern(
            "<span class=\"chip chip--external\"\\s+title=\"[^\"]+\">Zoe<span\\s+"
                + "class=\"visually-hidden\"> \\(kein Einheitsmitglied\\)</span></span>")
        .doesNotContain("??reputation");
  }

  @Test
  void theFiltersNarrowTheListFragment_andTheMinimumOffersTheScopesLadder() throws Exception {
    when(backendApiClient.get(UNITS, ReputationUnitOverviewResponse.class)).thenReturn(RESPONSE);

    String html =
        mockMvc
            .perform(
                get("/reputation/unit")
                    .param("fragment", "results")
                    .param("faction", CRUSADER.toString())
                    .param("scope", SECURITY.toString())
                    .param("min", TRUSTED.id().toString())
                    .with(member()))
            .andExpect(status().isOk())
            .andExpect(view().name("reputation/fragments/unit-standings :: results"))
            .andExpect(model().attribute("factionFilter", CRUSADER.toString()))
            .andExpect(model().attribute("scopeFilter", SECURITY.toString()))
            .andExpect(model().attribute("minFilter", TRUSTED.id().toString()))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-standing-id=\"" + TRUSTED.id() + "\"")
        .doesNotContain("data-standing-id=\"" + NEUTRAL.id() + "\"")
        .contains("data-list-total=\"1\"")
        .doesNotContain("reputation-unit-filter-form")
        .doesNotContain("<h1>");
  }

  @Test
  void aChosenScopeEnablesTheMinimumWithItsLadder_andWithoutOneItStaysDisabled() throws Exception {
    when(backendApiClient.get(UNITS, ReputationUnitOverviewResponse.class)).thenReturn(RESPONSE);

    String scoped =
        mockMvc
            .perform(get("/reputation/unit").param("scope", SECURITY.toString()).with(member()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String min = scoped.substring(scoped.indexOf("id=\"reputation-unit-min\""));
    min = min.substring(0, min.indexOf("</select>"));
    assertThat(min)
        .doesNotContain("disabled")
        .contains("data-ladder-for=\"" + SECURITY + "\"")
        .contains(">Neutral<")
        .contains(">Trusted<");

    String plain = renderPage();
    String unscoped = plain.substring(plain.indexOf("id=\"reputation-unit-min\""));
    unscoped = unscoped.substring(0, unscoped.indexOf("</select>"));
    assertThat(unscoped).contains("disabled").doesNotContain(">Trusted<");
  }

  @Test
  void aFilterWithoutMatchesOffersToClearIt() throws Exception {
    when(backendApiClient.get(UNITS, ReputationUnitOverviewResponse.class)).thenReturn(RESPONSE);

    assertThat(
            mockMvc
                .perform(get("/reputation/unit").param("search", "Vanduul").with(member()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .contains("Keine Treffer für diese Suche.")
        .containsPattern("href=\"/reputation/unit\"[^>]*data-testid=\"empty-state-action\"")
        .doesNotContain("data-testid=\"reputation-unit-row\"");
  }

  @Test
  void aUnitWithoutStandingsShowsTheEmptyState() throws Exception {
    when(backendApiClient.get(UNITS, ReputationUnitOverviewResponse.class))
        .thenReturn(
            new ReputationUnitOverviewResponse(
                List.of(
                    new ReputationUnitFactionDto(
                        CRUSADER,
                        "Crusader Security",
                        null,
                        List.of(
                            new ReputationUnitScopeDto(
                                HAULING,
                                "Hauling",
                                null,
                                List.of(step(NEUTRAL), step(TRUSTED))))))));

    assertThat(renderPage())
        .contains("Noch keine Rufstufen")
        .contains(">Crusader Security</option>")
        .doesNotContain("data-testid=\"empty-state-action\"")
        .doesNotContain("data-testid=\"reputation-unit-bands\"");
  }

  @Test
  void theQuickAccessIndexesTheTab() throws Exception {
    when(backendApiClient.get(UNITS, ReputationUnitOverviewResponse.class)).thenReturn(RESPONSE);

    String html = renderPage();
    int start = html.indexOf("data-testid=\"palette-source-pages\"");
    assertThat(start).as("the quick access's own page list").isNotNegative();

    assertThat(html.substring(start, html.indexOf("data-testid=\"palette-source-actions\"", start)))
        .containsPattern(
            "href=\"/reputation/unit\"[^>]*data-entry-key=\"personal.reputation.unit\""
                + "[^>]*data-starrable=\"true\"");
  }

  @Test
  void anUnreadableOverviewRendersAnError() throws Exception {
    when(backendApiClient.get(UNITS, ReputationUnitOverviewResponse.class))
        .thenThrow(new BackendServiceException("backend down", null, 503));

    assertThat(renderPage())
        .contains("data-testid=\"reputation-unit-load-error\"")
        .contains("Der Ruf der Org-Einheit konnte nicht geladen werden.")
        .doesNotContain("Noch keine Rufstufen");
  }
}
