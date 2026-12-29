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

package de.greluc.krt.profit.basetool.frontend.exchange.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeAreaSwitch;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeAreaSwitchDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeAreaSwitchUpdateRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeBulkUndoPreviewDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeBulkUndoRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeBulkUndoRunDetailDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeBulkUndoRunDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeClientCreateRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeClientDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeClientStatusRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeClientUsageDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeSettingsDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeSettingsUpdateRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * MVC test for {@link AdminExchangeClientsPageController} (REQ-XCH-003, REQ-XCH-034): the page and
 * its {@code registry} and {@code undoRuns} swaps render the switch, the clients and the bulk undo
 * runs, and every write is relayed to the backend's admin registry and bulk undo.
 */
@SpringBootTest
class AdminExchangeClientsPageControllerMvcTest {

  private static final UUID ID = UUID.fromString("7a0c7a0c-0000-4000-8000-00000000c11e");
  private static final UUID RUN = UUID.fromString("7a0c7a0c-0000-4000-8000-0000000000d0");

  /** The backend endpoint of an area switch, named by its path segment. */
  private static final String AREA_SWITCH = "/api/v1/connected-apps/admin/settings/{area}";

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  /** Stubs one active client with an override and a contact, and the switch turned on. */
  private void stubRegistry() {
    ExchangeClientDto client =
        new ExchangeClientDto(
            ID,
            "versekit",
            "VerseKit",
            "ACTIVE",
            List.of("exchange.connect", "exchange.stock.read"),
            "2.1.0",
            "https://versekit.example/privacy",
            240,
            null,
            null,
            null,
            15,
            Instant.parse("2026-09-27T08:00:00Z"),
            null,
            3L);
    when(backendApiClient.get(eq("/api/v1/connected-apps/admin/clients"), anyTypeRef()))
        .thenReturn(List.of(client));
    when(backendApiClient.get("/api/v1/connected-apps/admin/settings", ExchangeSettingsDto.class))
        .thenReturn(new ExchangeSettingsDto(true, null, 5L));
    when(backendApiClient.get(AREA_SWITCH, ExchangeAreaSwitchDto.class, "bank"))
        .thenReturn(new ExchangeAreaSwitchDto(false, null, 2L));
    when(backendApiClient.get(AREA_SWITCH, ExchangeAreaSwitchDto.class, "job-orders"))
        .thenReturn(new ExchangeAreaSwitchDto(true, Instant.parse("2026-11-20T09:00:00Z"), 7L));
    when(backendApiClient.get(AREA_SWITCH, ExchangeAreaSwitchDto.class, "job-order-writes"))
        .thenReturn(new ExchangeAreaSwitchDto(false, null, 4L));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void thePageShowsTheSwitchTheClientAndEveryCapabilityToGrant() throws Exception {
    stubRegistry();

    mockMvc
        .perform(get("/admin/exchange-clients"))
        .andExpect(status().isOk())
        .andExpect(view().name("exchange/admin/exchange-clients"))
        .andExpect(
            model().attribute("capabilities", AdminExchangeClientsPageController.CAPABILITIES))
        .andExpect(model().attributeDoesNotExist("error"))
        .andExpect(content().string(containsString("id=\"xc-registry-host\"")))
        .andExpect(content().string(containsString("data-enabled=\"true\"")))
        .andExpect(content().string(containsString("data-version=\"5\"")))
        .andExpect(content().string(containsString(">VerseKit<")))
        .andExpect(content().string(containsString(">Katalog 15 Übertragungen/Tag<")))
        .andExpect(content().string(containsString("data-version=\"3\"")))
        .andExpect(content().string(containsString("href=\"https://versekit.example/privacy\"")))
        .andExpect(content().string(containsString("value=\"exchange.drafts.refinery\"")))
        .andExpect(content().string(containsString("value=\"exchange.orgunits.read\"")))
        .andExpect(content().string(containsString("Eigene Einheiten lesen")))
        .andExpect(content().string(containsString("value=\"exchange.orgstock.read\"")))
        .andExpect(
            content()
                .string(containsString("Gemeinsamen Lagerbestand der eigenen Einheiten lesen")))
        .andExpect(content().string(containsString("value=\"exchange.orgstock.details\"")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "mit Namen im gemeinsamen Lagerbestand der Einheiten lesen, in denen du"
                            + " Logistiker bist")))
        .andExpect(content().string(containsString("value=\"exchange.loadouts.read\"")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "Deine Loadouts lesen, auch wie du an die Teile gekommen bist (Pledge"
                            + " eingeschlossen), und in deinen Handelsrouten und Flügen sehen, mit"
                            + " welchem Loadout gerechnet ist")))
        .andExpect(content().string(containsString("value=\"exchange.loadouts.write\"")))
        .andExpect(content().string(containsString("Deine Loadouts anlegen, ändern und löschen")))
        .andExpect(content().string(containsString("value=\"exchange.loadouts.notes\"")))
        .andExpect(
            content().string(containsString("Deine privaten Notizen zu Loadouts lesen und ändern")))
        .andExpect(content().string(containsString("value=\"exchange.loadouts.share\"")))
        .andExpect(
            content()
                .string(
                    containsString("Deine Loadouts per Freigabecode teilen und Freigaben beenden")))
        .andExpect(content().string(containsString("value=\"exchange.demand.details\"")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "Offene Aufträge mit Nummer, Auftraggeber und Kommentar der Einheiten"
                            + " lesen, in denen du Logistiker bist")))
        .andExpect(content().string(containsString("value=\"exchange.orgstock.write\"")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "Gemeinsamen Lagerbestand der Einheiten, in denen du Logistiker bist, ein-"
                            + " und ausbuchen")))
        .andExpect(content().string(containsString("value=\"exchange.refinery.read\"")))
        .andExpect(content().string(containsString("Deine Raffinerieaufträge lesen")))
        .andExpect(content().string(containsString("value=\"exchange.refinery.write\"")))
        .andExpect(content().string(containsString("value=\"exchange.refinery.store\"")))
        .andExpect(
            content().string(containsString("id=\"xc-requestsPerMinute\" min=\"1\" max=\"1200\"")))
        .andExpect(
            content().string(containsString("id=\"xc-writesPerDay\" min=\"1\" max=\"5000\"")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "id=\"xc-catalogMemberRequestsPerMinute\" min=\"1\" max=\"600\"")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "id=\"xc-catalogClientRequestsPerMinute\" min=\"1\" max=\"6000\"")))
        .andExpect(
            content()
                .string(containsString("id=\"xc-catalogTransfersPerDay\" min=\"1\" max=\"100\"")))
        .andExpect(content().string(not(containsString("??exchange.capability"))))
        .andExpect(content().string(not(containsString("??admin.exchangeClients"))));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void eachClientShowsItsConnectedMembersLastActivityAndTheGrafanaLink() throws Exception {
    stubRegistry();
    when(backendApiClient.get(eq("/api/v1/connected-apps/admin/clients/usage"), anyTypeRef()))
        .thenReturn(
            List.of(new ExchangeClientUsageDto(ID, 7L, Instant.parse("2026-09-27T09:30:00Z"))));

    mockMvc
        .perform(get("/admin/exchange-clients"))
        .andExpect(status().isOk())
        .andExpect(content().string(matchesPattern("(?s).*class=\"xc-members\"[^>]*>7<.*")))
        .andExpect(content().string(containsString("27.09.2026 09:30 UTC")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "href=\"https://grafana.profit-base.online/d/basetool-operations\"")));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void anUnreadableUsageLeavesThePageStanding() throws Exception {
    stubRegistry();
    when(backendApiClient.get(eq("/api/v1/connected-apps/admin/clients/usage"), anyTypeRef()))
        .thenThrow(new BackendServiceException("usage down", null, 503));

    mockMvc
        .perform(get("/admin/exchange-clients"))
        .andExpect(status().isOk())
        .andExpect(model().attributeDoesNotExist("error"))
        .andExpect(content().string(matchesPattern("(?s).*class=\"xc-members\"[^>]*>0<.*")))
        .andExpect(content().string(containsString(">VerseKit<")));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theRegistryFragmentRendersOnlyTheSwitchAndTheTable() throws Exception {
    stubRegistry();

    mockMvc
        .perform(get("/admin/exchange-clients").param("fragment", "registry"))
        .andExpect(status().isOk())
        .andExpect(view().name("exchange/admin/exchange-clients :: registry"))
        .andExpect(content().string(containsString("id=\"xc-table\"")))
        .andExpect(content().string(containsString("id=\"xc-switch\"")))
        .andExpect(content().string(not(containsString("id=\"xc-registry-host\""))))
        .andExpect(content().string(not(containsString("id=\"xc-form\""))));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aBackendOutageRendersTheFailureInsideTheFragmentWithoutASwitch() throws Exception {
    when(backendApiClient.get(eq("/api/v1/connected-apps/admin/clients"), anyTypeRef()))
        .thenThrow(new BackendServiceException("backend down", null, 503));

    mockMvc
        .perform(get("/admin/exchange-clients").param("fragment", "registry"))
        .andExpect(status().isOk())
        .andExpect(model().attribute("error", "admin.exchangeClients.error.load"))
        .andExpect(content().string(containsString("class=\"alert alert-danger\"")))
        .andExpect(content().string(not(containsString("id=\"xc-switch\""))))
        .andExpect(content().string(not(containsString("id=\"xc-empty\""))));
  }

  /**
   * The page renders on the list pattern (REQ-UI-027): page head with the system eyebrow, the count
   * and the one primary action, no hud-box, the stacked tables in flush cards, the translated
   * status, and the run list's empty state instead of a colspan row.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void thePageRendersTheListPattern() throws Exception {
    stubRegistry();

    String html =
        mockMvc
            .perform(get("/admin/exchange-clients").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    String head =
        html.substring(
            html.indexOf("data-testid=\"page-head\""), html.indexOf("id=\"xc-registry-host\""));
    assertThat(head)
        .containsPattern("class=\"page-eyebrow\"[^>]*>Betrieb<")
        .containsPattern("data-testid=\"page-head-count\"[^>]*>1<")
        .contains("data-list-count-for=\"xc-registry-host\"")
        .contains("data-xc-new");
    assertThat(head.split("btn--cta", -1)).hasSize(2);
    assertThat(html)
        .doesNotContain("class=\"greeting")
        .doesNotContain("hud-box")
        .doesNotContain("colspan")
        .contains("id=\"xc-table\" class=\"data-table data-table--stack xc-table\"")
        .contains("class=\"xc-capabilities-cell\"")
        .contains("data-list-total=\"1\"")
        .containsPattern(
            "class=\"cell-status\">\\s*<span class=\"chip chip--success\">Freigegeben<")
        .doesNotContain(">ACTIVE<")
        .contains("id=\"xc-undo-runs-empty\"");
  }

  /**
   * Each confirmation on the page labels its button with the action it confirms, in both languages,
   * and none borrows the notifications page's delete label.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void eachConfirmationNamesItsOwnAction() throws Exception {
    stubRegistry();

    String german = messageHolders(Locale.GERMAN);
    assertThat(german)
        .contains("data-confirm-widen-ok=\"Erweitern\"")
        .contains("data-confirm-suspend-ok=\"Sperren\"")
        .contains("data-confirm-off-ok=\"Ausschalten\"")
        .contains("data-confirm-on-ok=\"Einschalten\"")
        .contains("data-confirm-ok=\"Zurücknehmen\"")
        .doesNotContain("=\"Löschen\"");

    String english = messageHolders(Locale.ENGLISH);
    assertThat(english)
        .contains("data-confirm-widen-ok=\"Grant\"")
        .contains("data-confirm-suspend-ok=\"Suspend\"")
        .contains("data-confirm-off-ok=\"Turn off\"")
        .contains("data-confirm-on-ok=\"Turn on\"")
        .contains("data-confirm-ok=\"Undo\"")
        .doesNotContain("=\"Delete\"");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theUndoQuestionIsShortAndListsWhatToExpect_inGerman() throws Exception {
    String html = page("de");

    UndoQuestion question = UndoQuestion.of(html, "xc-undo-modal");
    assertThat(question.lead())
        .isEqualTo(
            "Setzt bei allen Mitgliedern zurück, was diese Anwendung seit dem gewählten"
                + " Zeitpunkt geändert hat. Bankanträge und Aufträge nimmt es nicht zurück;"
                + " was die Anwendung daran geändert hat, findest du in den Audit-Logs mit"
                + " dem Filter „Client“.");
    assertThat(question.points())
        .containsExactly(
            "Was danach jemand anderes geändert hat, bleibt.",
            "Freigaben, die sie seitdem gestartet hat, enden. Bei Schiffen mit"
                + " zurückgesetztem Typ enden auch die des Mitglieds.",
            "Fällt ein Loaner weg, gehen auch die eigenen Loadouts des Mitglieds darauf und ihre"
                + " Freigaben verloren. Sie kommen beim Rückgängigmachen nicht zurück.",
            "Notizen, Materialbörse-Angebote und Verkaufserlöse setzt es nicht zurück. Das Mitglied"
                + " muss ein wiederhergestelltes Loadout für den Einsatz erneut auswählen.");
    assertThat(html).contains("sich nicht wieder aktiv setzen, jetzt ist keins aktiv");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theUndoQuestionIsShortAndListsWhatToExpect_inEnglish() throws Exception {
    String html = page("en");

    UndoQuestion question = UndoQuestion.of(html, "xc-undo-modal");
    assertThat(question.lead())
        .isEqualTo(
            "Undoes, for every member, what this application changed since the chosen"
                + " time. Bank requests and job orders are not undone; you find what the"
                + " application changed in them in the Audit Logs with the Client filter.");
    assertThat(question.points())
        .containsExactly(
            "Whatever someone else changed afterwards stays.",
            "Shares it started since then end. On ships whose type is set back, the"
                + " member's own end too.",
            "Losing a loaner deletes all its loadouts and shares, including the member's own. Undo"
                + " cannot bring them back.",
            "Undo does not restore notes, Materialbörse offers or sale proceeds. The member must"
                + " select a restored loadout again for its mission.");
    assertThat(html).contains("could not be made active again, none is active now");
  }

  /**
   * Renders the page with the stubbed registry.
   *
   * @param language the language of the texts
   * @return the page
   * @throws Exception when the request fails
   */
  private String page(String language) throws Exception {
    stubRegistry();
    return mockMvc
        .perform(get("/admin/exchange-clients").param("lang", language))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /**
   * Renders the page in one language and returns the opening tags of its two message holders,
   * {@code #xc-i18n} and {@code #xc-undo-i18n}, which carry every confirmation text of the page.
   *
   * @param locale the request's language
   * @return both holders' opening tags, one per line
   * @throws Exception if the request fails
   */
  private String messageHolders(Locale locale) throws Exception {
    String html =
        mockMvc
            .perform(get("/admin/exchange-clients").param("lang", locale.getLanguage()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    Matcher holders = Pattern.compile("<span id=\"xc-(?:undo-)?i18n\"[^>]*>").matcher(html);
    List<String> tags = holders.results().map(MatchResult::group).toList();
    assertThat(tags).hasSize(2);
    return String.join("\n", tags);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aRegistrationIsRelayedToTheBackend() throws Exception {
    when(backendApiClient.post(
            eq("/api/v1/connected-apps/admin/clients"), any(), eq(ExchangeClientDto.class)))
        .thenReturn(null);

    mockMvc
        .perform(
            post("/admin/exchange-clients")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"clientId\":\"versekit\",\"displayName\":\"VerseKit\","
                        + "\"capabilities\":[\"exchange.connect\"],\"requestsPerMinute\":null}"))
        .andExpect(status().isOk());

    ArgumentCaptor<Object> body = ArgumentCaptor.forClass(Object.class);
    verify(backendApiClient)
        .post(
            eq("/api/v1/connected-apps/admin/clients"),
            body.capture(),
            eq(ExchangeClientDto.class));
    assertThat(body.getValue())
        .isEqualTo(
            new ExchangeClientCreateRequest(
                "versekit",
                "VerseKit",
                List.of("exchange.connect"),
                null,
                null,
                null,
                null,
                null,
                null,
                null));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aSuspensionCarriesTheVersionToTheBackend() throws Exception {
    mockMvc
        .perform(
            post("/admin/exchange-clients/" + ID + "/suspend")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":3}"))
        .andExpect(status().isOk());

    verify(backendApiClient)
        .post(
            "/api/v1/connected-apps/admin/clients/{id}/suspend",
            new ExchangeClientStatusRequest(3L),
            ExchangeClientDto.class,
            ID);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theSwitchIsRelayedAndAConflictComesBackAsAConflict() throws Exception {
    when(backendApiClient.put(
            eq("/api/v1/connected-apps/admin/settings"),
            eq(new ExchangeSettingsUpdateRequest(false, 5L)),
            eq(ExchangeSettingsDto.class)))
        .thenThrow(new BackendServiceException("stale", null, 409));

    mockMvc
        .perform(
            put("/admin/exchange-clients/settings")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false,\"version\":5}"))
        .andExpect(status().isConflict());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theRegistryFragmentRendersTheBankSwitchWithItsOwnVersion() throws Exception {
    stubRegistry();

    String html =
        mockMvc
            .perform(
                get("/admin/exchange-clients").param("fragment", "registry").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern("id=\"xc-bank-switch\"[^>]*data-enabled=\"false\"[^>]*data-version=\"2\"")
        .containsPattern("id=\"xc-switch\"[^>]*data-version=\"5\"")
        .contains("Kartellbank im Datenaustausch")
        .containsPattern("data-xc-area-switch=\"xc-bank-switch\"[^>]*>Einschalten<");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theBankSwitchIsRelayedWithItsOwnVersionAndAConflictComesBackAsAConflict() throws Exception {
    when(backendApiClient.put(
            eq(AREA_SWITCH),
            eq(new ExchangeAreaSwitchUpdateRequest(true, 2L)),
            eq(ExchangeAreaSwitchDto.class),
            eq("bank")))
        .thenReturn(new ExchangeAreaSwitchDto(true, Instant.parse("2026-11-08T12:00:00Z"), 3L))
        .thenThrow(new BackendServiceException("stale", null, 409));

    mockMvc
        .perform(
            put("/admin/exchange-clients/settings/bank")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"version\":2}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.version").value(3));
    mockMvc
        .perform(
            put("/admin/exchange-clients/settings/bank")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"version\":2}"))
        .andExpect(status().isConflict());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theBankSwitchConfirmationsAreTranslated() throws Exception {
    stubRegistry();

    assertThat(switchCard(Locale.GERMAN, "xc-bank-switch"))
        .contains("data-confirm-off-title=\"Kartellbank im Datenaustausch ausschalten?\"");
    assertThat(switchCard(Locale.ENGLISH, "xc-bank-switch"))
        .contains("data-confirm-on-title=\"Switch the Kartellbank on in the data exchange?\"");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theRegistryFragmentRendersBothJobOrderSwitchesWithTheirOwnVersions() throws Exception {
    stubRegistry();

    String html =
        mockMvc
            .perform(
                get("/admin/exchange-clients").param("fragment", "registry").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern(
            "id=\"xc-job-order-switch\"[^>]*data-enabled=\"true\"[^>]*data-version=\"7\"")
        .containsPattern(
            "id=\"xc-job-order-writes-switch\"[^>]*data-enabled=\"false\"[^>]*data-version=\"4\"")
        .contains("Aufträge im Datenaustausch")
        .contains("Auftragsänderungen im Datenaustausch")
        .containsPattern("data-xc-area-switch=\"xc-job-order-switch\"[^>]*>Ausschalten<")
        .containsPattern("data-xc-area-switch=\"xc-job-order-writes-switch\"[^>]*>Einschalten<");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aFailedLoadRendersNoJobOrderSwitch() throws Exception {
    when(backendApiClient.get(eq("/api/v1/connected-apps/admin/clients"), anyTypeRef()))
        .thenThrow(new BackendServiceException("down", null, 503));

    mockMvc
        .perform(get("/admin/exchange-clients").param("fragment", "registry"))
        .andExpect(status().isOk())
        .andExpect(model().attribute("areaSwitches", Map.of()))
        .andExpect(content().string(not(containsString("xc-job-order-switch"))));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void bothJobOrderSwitchesAreRelayedWithTheirOwnVersionsAndAConflictComesBackAsAConflict()
      throws Exception {
    when(backendApiClient.put(
            eq(AREA_SWITCH),
            eq(new ExchangeAreaSwitchUpdateRequest(false, 7L)),
            eq(ExchangeAreaSwitchDto.class),
            eq("job-orders")))
        .thenReturn(new ExchangeAreaSwitchDto(false, Instant.parse("2026-11-21T10:00:00Z"), 8L))
        .thenThrow(new BackendServiceException("stale", null, 409));
    when(backendApiClient.put(
            eq(AREA_SWITCH),
            eq(new ExchangeAreaSwitchUpdateRequest(true, 4L)),
            eq(ExchangeAreaSwitchDto.class),
            eq("job-order-writes")))
        .thenReturn(new ExchangeAreaSwitchDto(true, Instant.parse("2026-11-21T10:05:00Z"), 5L));

    mockMvc
        .perform(
            put("/admin/exchange-clients/settings/job-orders")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false,\"version\":7}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(false))
        .andExpect(jsonPath("$.version").value(8));
    mockMvc
        .perform(
            put("/admin/exchange-clients/settings/job-orders")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false,\"version\":7}"))
        .andExpect(status().isConflict());
    mockMvc
        .perform(
            put("/admin/exchange-clients/settings/job-order-writes")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"version\":4}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.version").value(5));
  }

  @Test
  @WithMockUser(roles = "OFFICER")
  void onlyAnAdminFlipsAJobOrderSwitch() throws Exception {
    for (String path :
        new String[] {
          "/admin/exchange-clients/settings/job-orders",
          "/admin/exchange-clients/settings/job-order-writes"
        }) {
      mockMvc
          .perform(
              put(path)
                  .header("X-Requested-With", "XMLHttpRequest")
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"enabled\":true,\"version\":0}"))
          .andExpect(status().isForbidden());
    }
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theJobOrderSwitchConfirmationsAreTranslated() throws Exception {
    stubRegistry();

    assertThat(switchCard(Locale.GERMAN, "xc-job-order-switch"))
        .contains("data-confirm-off-title=\"Aufträge im Datenaustausch ausschalten?\"");
    assertThat(switchCard(Locale.GERMAN, "xc-job-order-writes-switch"))
        .contains("data-confirm-off-title=\"Auftragsänderungen im Datenaustausch ausschalten?\"");
    assertThat(switchCard(Locale.ENGLISH, "xc-job-order-switch"))
        .contains("data-confirm-on-title=\"Switch job orders on in the data exchange?\"");
    assertThat(switchCard(Locale.ENGLISH, "xc-job-order-writes-switch"))
        .contains("data-confirm-on-title=\"Switch job-order changes on in the data exchange?\"");
  }

  @ParameterizedTest
  @EnumSource(ExchangeAreaSwitch.class)
  @WithMockUser(roles = "ADMIN")
  void everyAreaSwitchIsRenderedAndRelayedUnderItsOwnSegment(ExchangeAreaSwitch area)
      throws Exception {
    stubRegistry();
    when(backendApiClient.put(
            eq(AREA_SWITCH),
            eq(new ExchangeAreaSwitchUpdateRequest(false, 9L)),
            eq(ExchangeAreaSwitchDto.class),
            eq(segment(area))))
        .thenReturn(new ExchangeAreaSwitchDto(false, Instant.parse("2026-11-24T08:00:00Z"), 10L));

    mockMvc
        .perform(
            put("/admin/exchange-clients/settings/" + segment(area))
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false,\"version\":9}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(10));

    for (Locale locale : List.of(Locale.GERMAN, Locale.ENGLISH)) {
      assertThat(switchCard(locale, cardId(area)))
          .as("the %s card in %s", area, locale)
          .contains("data-xc-area=\"" + segment(area) + "\"")
          .contains("data-xc-area-switch=\"" + cardId(area) + "\"")
          .doesNotContain("??");
    }
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void anUnknownAreaSwitchIsNotRelayed() throws Exception {
    mockMvc
        .perform(
            put("/admin/exchange-clients/settings/garage")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"version\":0}"))
        .andExpect(status().isNotFound());

    verify(backendApiClient, never())
        .put(anyString(), any(), eq(ExchangeAreaSwitchDto.class), any(Object[].class));
  }

  /**
   * Renders the page in one language and returns one area switch card.
   *
   * @param locale the request's language
   * @param cardId the card's id
   * @return the card's markup
   * @throws Exception if the request fails
   */
  private String switchCard(Locale locale, String cardId) throws Exception {
    stubRegistry();
    String html =
        mockMvc
            .perform(get("/admin/exchange-clients").param("lang", locale.getLanguage()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    Matcher card =
        Pattern.compile("<section[^>]*id=\"" + cardId + "\".*?</section>", Pattern.DOTALL)
            .matcher(html);
    assertThat(card.find()).as("the card %s", cardId).isTrue();
    return card.group();
  }

  /**
   * Names the path segment of an area switch.
   *
   * @param area the switch
   * @return its segment
   */
  private static String segment(ExchangeAreaSwitch area) {
    return switch (area) {
      case BANK -> "bank";
      case JOB_ORDERS -> "job-orders";
      case JOB_ORDER_WRITES -> "job-order-writes";
    };
  }

  /**
   * Names the card id of an area switch.
   *
   * @param area the switch
   * @return its card id
   */
  private static String cardId(ExchangeAreaSwitch area) {
    return switch (area) {
      case BANK -> "xc-bank-switch";
      case JOB_ORDERS -> "xc-job-order-switch";
      case JOB_ORDER_WRITES -> "xc-job-order-writes-switch";
    };
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void oneClientIsReturnedForTheEditForm() throws Exception {
    stubRegistry();
    when(backendApiClient.get(
            "/api/v1/connected-apps/admin/clients/{id}", ExchangeClientDto.class, ID))
        .thenReturn(
            new ExchangeClientDto(
                ID,
                "versekit",
                "VerseKit",
                "SUSPENDED",
                List.of("exchange.connect"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                4L));

    mockMvc
        .perform(get("/admin/exchange-clients/" + ID).header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SUSPENDED"))
        .andExpect(jsonPath("$.version").value(4));
  }

  /**
   * Builds a bulk undo run of the stubbed client.
   *
   * @param status the run's state
   * @return the run
   */
  private static ExchangeBulkUndoRunDto run(String status) {
    return new ExchangeBulkUndoRunDto(
        RUN,
        ID,
        "versekit",
        "VerseKit",
        status,
        Instant.parse("2026-09-27T12:00:00Z"),
        null,
        "SHIP",
        "Admin One",
        3,
        2,
        0,
        5,
        1,
        Instant.parse("2026-09-27T18:00:00Z"),
        null);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theUndoRunsFragmentShowsARunningRunAndAsksToBePolled() throws Exception {
    stubRegistry();
    when(backendApiClient.get(eq("/api/v1/connected-apps/admin/undo-runs"), anyTypeRef()))
        .thenReturn(List.of(run("RUNNING")));

    mockMvc
        .perform(get("/admin/exchange-clients").param("fragment", "undoRuns"))
        .andExpect(status().isOk())
        .andExpect(view().name("exchange/admin/exchange-clients :: undoRuns"))
        .andExpect(content().string(containsString("data-xc-running=\"true\"")))
        .andExpect(content().string(containsString("data-run-id=\"" + RUN + "\"")))
        .andExpect(content().string(containsString("27.09.2026 18:00 UTC")))
        .andExpect(content().string(containsString("chip chip--info")))
        .andExpect(content().string(not(containsString("id=\"xc-table\""))))
        .andExpect(content().string(not(containsString("??admin.exchangeClients"))));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void thePageOffersTheUndoPerClientAndStopsPollingWhenNothingRuns() throws Exception {
    stubRegistry();
    when(backendApiClient.get(eq("/api/v1/connected-apps/admin/undo-runs"), anyTypeRef()))
        .thenReturn(List.of(run("COMPLETED")));

    mockMvc
        .perform(get("/admin/exchange-clients"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-xc-undo")))
        .andExpect(content().string(containsString("id=\"xc-undo-modal\"")))
        .andExpect(content().string(containsString("id=\"xc-undo-run-modal\"")))
        .andExpect(content().string(containsString("data-reason-busy=\"noch nicht zurückgenommen")))
        .andExpect(content().string(containsString("data-xc-running=\"false\"")))
        .andExpect(content().string(containsString("chip chip--success")))
        .andExpect(content().string(not(containsString("??admin.exchangeClients"))));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aBulkUndoIsPreviewedAndStartedWithItsScope() throws Exception {
    ExchangeBulkUndoRequest scope =
        new ExchangeBulkUndoRequest(Instant.parse("2026-09-27T12:00:00Z"), null, "SHIP");
    when(backendApiClient.post(
            "/api/v1/connected-apps/admin/clients/{id}/undo/preview",
            scope,
            ExchangeBulkUndoPreviewDto.class,
            ID))
        .thenReturn(new ExchangeBulkUndoPreviewDto(scope.since(), 3, 12L, true));
    when(backendApiClient.post(
            "/api/v1/connected-apps/admin/clients/{id}/undo",
            scope,
            ExchangeBulkUndoRunDto.class,
            ID))
        .thenReturn(run("RUNNING"));
    String body = "{\"since\":\"2026-09-27T12:00:00Z\",\"resource\":\"SHIP\"}";

    mockMvc
        .perform(
            post("/admin/exchange-clients/" + ID + "/undo/preview")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.members").value(3))
        .andExpect(jsonPath("$.clientActive").value(true));
    mockMvc
        .perform(
            post("/admin/exchange-clients/" + ID + "/undo")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("RUNNING"));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aSecondRunIsRelayedAsAConflict() throws Exception {
    when(backendApiClient.post(
            eq("/api/v1/connected-apps/admin/clients/{id}/undo"),
            any(),
            eq(ExchangeBulkUndoRunDto.class),
            eq(ID)))
        .thenThrow(new BackendServiceException("running", null, 409));

    mockMvc
        .perform(
            post("/admin/exchange-clients/" + ID + "/undo")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"since\":\"2026-09-27T12:00:00Z\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theInstallationsAndARunsSkippedEntriesAreRelayed() throws Exception {
    when(backendApiClient.get(
            eq("/api/v1/connected-apps/admin/clients/{id}/undo/installations?since={since}"),
            anyTypeRef(),
            eq(ID),
            eq("2026-09-27T12:00:00Z")))
        .thenReturn(List.of());
    when(backendApiClient.get(
            "/api/v1/connected-apps/admin/undo-runs/{runId}",
            ExchangeBulkUndoRunDetailDto.class,
            RUN))
        .thenReturn(
            new ExchangeBulkUndoRunDetailDto(
                run("COMPLETED"),
                List.of(
                    new ExchangeBulkUndoRunDetailDto.SkippedEntry(
                        "Member", "SHIP", "Cutlass", "CHANGED_AFTERWARDS")),
                1L,
                List.of(new ExchangeBulkUndoRunDetailDto.InactiveLoadout("Member", "Cargo")),
                1L));

    mockMvc
        .perform(
            get("/admin/exchange-clients/" + ID + "/undo/installations")
                .param("since", "2026-09-27T12:00:00Z")
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
    mockMvc
        .perform(
            get("/admin/exchange-clients/undo-runs/" + RUN)
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.skipped[0].reason").value("CHANGED_AFTERWARDS"))
        .andExpect(jsonPath("$.skippedTotal").value(1))
        .andExpect(jsonPath("$.inactiveLoadouts[0].loadout").value("Cargo"))
        .andExpect(jsonPath("$.inactiveLoadoutsTotal").value(1));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMemberIsRefused() throws Exception {
    mockMvc.perform(get("/admin/exchange-clients")).andExpect(status().isForbidden());
  }
}
