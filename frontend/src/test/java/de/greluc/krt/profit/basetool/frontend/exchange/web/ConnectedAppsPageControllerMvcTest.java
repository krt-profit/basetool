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
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppActivityDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedInstallationDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeUndoRequestDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeUndoResultDto.LeftOutItem;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotName;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPosition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotStep;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * MVC test for {@link ConnectedAppsPageController} and {@link ConnectedAppsRelayController}
 * (REQ-XCH-008, REQ-XCH-032): the page lists the member's clients with the client name before every
 * installation label, the {@code apps} swap renders only the list, and both disconnects are
 * relayed.
 */
@SpringBootTest
class ConnectedAppsPageControllerMvcTest {

  private static final UUID INSTALLATION = UUID.fromString("7a0c7a0c-0000-4000-8000-0000000001a5");

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  /** Stubs one connected client with a labelled and an unlabelled installation. */
  private void stubApps() {
    ConnectedAppDto app =
        new ConnectedAppDto(
            "versekit",
            "VerseKit",
            List.of("exchange.connect", "exchange.stock.read"),
            List.of(
                new ConnectedInstallationDto(
                    INSTALLATION,
                    "Basetool-Support <b>Code eingeben</b>",
                    Instant.parse("2026-09-27T08:00:00Z"),
                    Instant.parse("2026-09-27T09:30:00Z"),
                    false),
                new ConnectedInstallationDto(UUID.randomUUID(), null, null, null, true)),
            List.of(
                new ConnectedAppActivityDto(
                    Instant.parse("2026-09-27T10:00:00Z"),
                    "BLUEPRINT",
                    "BLUEPRINT_REMOVE",
                    "Arclight <i>Pistol</i>",
                    true)),
            2);
    when(backendApiClient.get(eq("/api/v1/connected-apps"), anyTypeRef())).thenReturn(List.of(app));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theClientNameComesBeforeEveryLabelAndTheLabelIsEscaped() throws Exception {
    stubApps();

    mockMvc
        .perform(get("/connected-apps"))
        .andExpect(status().isOk())
        .andExpect(view().name("exchange/connected-apps"))
        .andExpect(content().string(containsString("id=\"ca-host\"")))
        .andExpect(content().string(containsString("data-client-id=\"versekit\"")))
        .andExpect(content().string(containsString("VerseKit – „Basetool-Support &lt;b&gt;")))
        .andExpect(content().string(not(containsString("<b>Code eingeben</b>"))))
        .andExpect(content().string(containsString("VerseKit – Installation ohne Namen")))
        .andExpect(content().string(containsString("27.09.2026 08:00 UTC")))
        .andExpect(content().string(containsString("data-installation-id=\"" + INSTALLATION)))
        .andExpect(content().string(not(containsString("??"))));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theListShowsTheLatestChangesEscapedAndHighlightsANewInstallation() throws Exception {
    stubApps();

    mockMvc
        .perform(get("/connected-apps"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-testid=\"ca-activity\"")))
        .andExpect(content().string(containsString("Blueprint entfernt")))
        .andExpect(content().string(containsString("(zurückgenommen)")))
        .andExpect(content().string(containsString("Arclight &lt;i&gt;Pistol&lt;/i&gt;")))
        .andExpect(content().string(containsString("27.09.2026 10:00 UTC")))
        .andExpect(content().string(containsString("data-ca-unseen")))
        .andExpect(content().string(containsString("ca-unseen")))
        .andExpect(content().string(containsString("id=\"ca-unseen-notice\"")))
        .andExpect(content().string(containsString("trenne sie sofort")))
        .andExpect(content().string(containsString("data-ca-mark-seen")))
        .andExpect(model().attribute("anyUnseen", true));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theRunningSharesOfAnApplicationAreNamed_andAskedAboutBeforeItIsDisconnected()
      throws Exception {
    stubApps();

    mockMvc
        .perform(get("/connected-apps").locale(Locale.GERMAN))
        .andExpect(content().string(containsString("data-shares=\"2\"")))
        .andExpect(content().string(containsString("Freigaben dieser Anwendung: 2")))
        .andExpect(content().string(containsString("gestartet hat, laufen weiter: {0}")));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theUndoPeriodComesBeforeTheWarningsAndTheActionsStayInTheFooter() throws Exception {
    assertThat(page("de"))
        .containsSubsequence(
            "id=\"ca-undo-form\"",
            "id=\"ca-undo-span\"",
            "<ul class=\"help-card__list",
            "class=\"krt-modal-foot\"",
            "data-testid=\"ca-undo-submit\"");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theUndoQuestionIsShortAndListsWhatToExpect_inGerman() throws Exception {
    String html = page("de");

    UndoQuestion question = UndoQuestion.of(html, "ca-undo-modal");
    assertThat(question.lead())
        .isEqualTo(
            "Setzt zurück, was diese Anwendung im gewählten Zeitraum für dich geändert"
                + " hat, auch Raffinerieaufträge und das gemeinsame Lager deiner Einheiten."
                + " Bankanträge und Aufträge nimmt es nicht zurück; die änderst du selbst im"
                + " Basetool.");
    assertThat(question.points())
        .containsExactly(
            "Was du oder andere danach geändert haben, bleibt.",
            "Freigaben, die sie in dieser Zeit gestartet hat, enden. Bei Schiffen mit"
                + " zurückgesetztem Typ enden auch deine.",
            "Fällt ein Loaner weg, gehen auch deine eigenen Loadouts darauf und ihre Freigaben"
                + " verloren. Sie kommen beim Rückgängigmachen nicht zurück.",
            "Notizen, Materialbörse-Angebote und Verkaufserlöse setzt es nicht zurück. Wähle ein"
                + " wiederhergestelltes Loadout für den Einsatz erneut aus.");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theUndoQuestionIsShortAndListsWhatToExpect_inEnglish() throws Exception {
    String html = page("en");

    UndoQuestion question = UndoQuestion.of(html, "ca-undo-modal");
    assertThat(question.lead())
        .isEqualTo(
            "Sets back what this application changed for you during the chosen period,"
                + " refinery orders and the shared warehouse of your org units included. Bank"
                + " requests and job orders are not undone; you change those yourself in the"
                + " Basetool.");
    assertThat(question.points())
        .containsExactly(
            "Whatever you or others changed afterwards stays.",
            "Shares it started in that time end. On ships whose type is set back, yours"
                + " end too.",
            "Losing a loaner deletes all its loadouts and shares, including yours. Undo cannot"
                + " bring them back.",
            "Undo does not restore notes, Materialbörse offers or sale proceeds. Select a restored"
                + " loadout again for its mission.");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theReasonsOfASkippedLoadoutAreNamed_inGerman() throws Exception {
    assertThat(page("de"))
        .contains("trägt ein Loadout oder eine Notiz von dir")
        .contains("oder ein Loadout, das du geteilt oder für")
        .contains("sich nicht wieder aktiv setzen, jetzt ist keins aktiv")
        .contains("von dir geteilt oder für einen offenen");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theReasonsOfASkippedLoadoutAreNamed_inEnglish() throws Exception {
    assertThat(page("en"))
        .contains("holds a loadout or note of yours")
        .contains("or a loadout you shared or chose for an")
        .contains("could not be made active again, none is active now")
        .contains("shared by you or chosen for an open");
  }

  /**
   * Renders the page with the stubbed applications.
   *
   * @param language the language of the texts
   * @return the page
   * @throws Exception when the request fails
   */
  private String page(String language) throws Exception {
    stubApps();
    return mockMvc
        .perform(get("/connected-apps").param("lang", language))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theOrgUnitsCapabilityIsNamedInGermanAndEnglish() throws Exception {
    ConnectedAppDto app =
        new ConnectedAppDto(
            "versekit",
            "VerseKit",
            List.of("exchange.connect", "exchange.orgunits.read"),
            List.of(new ConnectedInstallationDto(INSTALLATION, "Desktop", null, null, false)),
            List.of(),
            0);
    when(backendApiClient.get(eq("/api/v1/connected-apps"), anyTypeRef())).thenReturn(List.of(app));

    mockMvc
        .perform(get("/connected-apps").locale(Locale.GERMAN))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Eigene Einheiten lesen")))
        .andExpect(content().string(not(containsString("??"))));
    mockMvc
        .perform(get("/connected-apps").param("lang", "en"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Read your own org units")))
        .andExpect(content().string(not(containsString("??"))));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theRefineryCapabilitiesAreNamedInGermanAndEnglish() throws Exception {
    ConnectedAppDto app =
        new ConnectedAppDto(
            "versekit",
            "VerseKit",
            List.of(
                "exchange.connect",
                "exchange.refinery.read",
                "exchange.refinery.write",
                "exchange.refinery.store"),
            List.of(new ConnectedInstallationDto(INSTALLATION, "Desktop", null, null, false)),
            List.of(),
            0);
    when(backendApiClient.get(eq("/api/v1/connected-apps"), anyTypeRef())).thenReturn(List.of(app));

    mockMvc
        .perform(get("/connected-apps").locale(Locale.GERMAN))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Deine Raffinerieaufträge lesen")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "Deine Raffinerieaufträge anlegen, ändern, abholen, abbrechen und"
                            + " löschen")))
        .andExpect(
            content().string(containsString("Den Ertrag abgeholter Raffinerieaufträge einlagern")))
        .andExpect(content().string(not(containsString("??"))));
    mockMvc
        .perform(get("/connected-apps").param("lang", "en"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Read your refinery orders")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "Create, change, pick up, cancel and delete your refinery orders")))
        .andExpect(
            content()
                .string(containsString("Book the yield of picked-up refinery orders into stock")))
        .andExpect(content().string(not(containsString("??"))));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void everyRefineryActivityIsNamedInGermanAndEnglishInsteadOfItsCode() throws Exception {
    List<String> actions =
        List.of(
            "REFINERY_CREATE",
            "REFINERY_UPDATE",
            "REFINERY_GOOD_ADD",
            "REFINERY_GOOD_UPDATE",
            "REFINERY_GOOD_REMOVE",
            "REFINERY_CANCEL",
            "REFINERY_DELETE",
            "REFINERY_PICKUP");
    ConnectedAppDto app =
        new ConnectedAppDto(
            "versekit",
            "VerseKit",
            List.of("exchange.connect", "exchange.refinery.write"),
            List.of(new ConnectedInstallationDto(INSTALLATION, "Desktop", null, null, false)),
            actions.stream()
                .map(action ->
                    new ConnectedAppActivityDto(
                        Instant.parse("2026-11-08T10:00:00Z"),
                        "REFINERY_ORDER",
                        action,
                        "ARC-L1",
                        false))
                .toList(),
            0);
    when(backendApiClient.get(eq("/api/v1/connected-apps"), anyTypeRef())).thenReturn(List.of(app));

    String german =
        mockMvc
            .perform(get("/connected-apps").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Raffinerieauftrag abgeholt")))
            .andExpect(content().string(containsString("Raffinerieauftrag gelöscht")))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String english =
        mockMvc
            .perform(get("/connected-apps").param("lang", "en"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Material added to a refinery order")))
            .andExpect(content().string(containsString("Refinery order picked up")))
            .andReturn()
            .getResponse()
            .getContentAsString();
    actions.forEach(action -> {
      assertThat(german).doesNotContain(">" + action + "<");
      assertThat(english).doesNotContain(">" + action + "<");
    });
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theOrgStockCapabilitiesAreNamedInGermanAndEnglish() throws Exception {
    ConnectedAppDto app =
        new ConnectedAppDto(
            "versekit",
            "VerseKit",
            List.of(
                "exchange.connect",
                "exchange.orgstock.read",
                "exchange.orgstock.details",
                "exchange.orgstock.write"),
            List.of(new ConnectedInstallationDto(INSTALLATION, "Desktop", null, null, false)),
            List.of(),
            0);
    when(backendApiClient.get(eq("/api/v1/connected-apps"), anyTypeRef())).thenReturn(List.of(app));

    mockMvc
        .perform(get("/connected-apps").locale(Locale.GERMAN))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(containsString("Gemeinsamen Lagerbestand der eigenen Einheiten lesen")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "mit Namen im gemeinsamen Lagerbestand der Einheiten lesen, in denen du"
                            + " Logistiker bist")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "Gemeinsamen Lagerbestand der Einheiten, in denen du Logistiker bist, ein-"
                            + " und ausbuchen")))
        .andExpect(content().string(not(containsString("??"))));
    mockMvc
        .perform(get("/connected-apps").param("lang", "en"))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(containsString("Read the shared warehouse stock of your own org units")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "Read single entries with names in the shared warehouse stock of the org"
                            + " units in which you are a logistician")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "Book, sell, move and edit the shared warehouse stock of the org units")))
        .andExpect(content().string(not(containsString("??"))));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void withoutANewInstallationThereIsNoNoticeAndNoSeenControl() throws Exception {
    ConnectedAppDto app =
        new ConnectedAppDto(
            "versekit",
            "VerseKit",
            List.of("exchange.connect"),
            List.of(new ConnectedInstallationDto(INSTALLATION, "Desktop", null, null, false)),
            List.of(),
            0);
    when(backendApiClient.get(eq("/api/v1/connected-apps"), anyTypeRef())).thenReturn(List.of(app));

    mockMvc
        .perform(get("/connected-apps").param("fragment", "apps"))
        .andExpect(status().isOk())
        .andExpect(model().attribute("anyUnseen", false))
        .andExpect(content().string(not(containsString("ca-unseen-notice"))))
        .andExpect(content().string(not(containsString("data-ca-mark-seen"))));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void thePageLinksThePublicListOfApprovedApplicationsInANewTab() throws Exception {
    when(backendApiClient.get(eq("/api/v1/connected-apps"), anyTypeRef())).thenReturn(List.of());

    mockMvc
        .perform(get("/connected-apps"))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    containsString(
                        "href=\"https://github.com/krt-profit/basetool/blob/main/docs/legal/"
                            + "approved-clients.md\"")))
        .andExpect(
            content().string(containsString("target=\"_blank\" rel=\"noopener noreferrer\"")))
        .andExpect(content().string(containsString("data-testid=\"ca-approved-clients\"")))
        .andExpect(content().string(containsString("Liste der zugelassenen Anwendungen")))
        .andExpect(content().string(containsString("Nur zugelassene Anwendungen dürfen")));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void markingOneInstallationSeenIsRelayed() throws Exception {
    mockMvc
        .perform(
            post("/connected-apps/installations/" + INSTALLATION + "/seen")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf()))
        .andExpect(status().isNoContent());

    verify(backendApiClient)
        .post(
            "/api/v1/connected-apps/installations/{installationId}/seen",
            null,
            Void.class,
            INSTALLATION);
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theBulkSeenRouteIsGone() throws Exception {
    mockMvc.perform(
        post("/connected-apps/seen").header("X-Requested-With", "XMLHttpRequest").with(csrf()));

    verify(backendApiClient, never()).post(eq("/api/v1/connected-apps/seen"), any(), any());
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theAppsFragmentRendersOnlyTheList() throws Exception {
    stubApps();

    mockMvc
        .perform(get("/connected-apps").param("fragment", "apps"))
        .andExpect(status().isOk())
        .andExpect(view().name("exchange/connected-apps :: apps"))
        .andExpect(content().string(containsString("data-client-id=\"versekit\"")))
        .andExpect(content().string(not(containsString("id=\"ca-host\""))));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void noConnectionShowsTheEmptyState() throws Exception {
    when(backendApiClient.get(eq("/api/v1/connected-apps"), anyTypeRef())).thenReturn(List.of());

    mockMvc
        .perform(get("/connected-apps"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("id=\"ca-empty\"")))
        .andExpect(content().string(containsString("class=\"empty-state\"")));
  }

  /**
   * The page follows the list pattern (REQ-UI-027): the page head with the personal eyebrow, one
   * card per application in an auto grid, the installations and the activity as stacked tables,
   * disconnecting as a quiet danger action, and no HUD box or greeting banner.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void thePageShowsOneCardPerApplication() throws Exception {
    stubApps();

    String html =
        mockMvc
            .perform(get("/connected-apps"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    org.assertj.core.api.Assertions.assertThat(html)
        .contains("class=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\"[^>]*>Persönlich<")
        .contains("class=\"grid-auto ca-apps\"")
        .contains(
            "<section class=\"card ca-app\" data-client-id=\"versekit\""
                + " data-focus-id=\"versekit\" data-shares=\"2\">")
        .contains("class=\"data-table data-table--stack ca-installations\"")
        .contains("class=\"data-table data-table--stack ca-activity\"")
        .contains("class=\"btn btn-quiet-danger btn-xs\" data-ca-disconnect-client")
        .contains("class=\"btn btn-quiet-danger btn-xs\" data-ca-disconnect-installation")
        .doesNotContain("btn--cta")
        .doesNotContain("hud-box")
        .doesNotContain("class=\"greeting")
        .doesNotContain("colspan");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aBackendOutageRendersTheFailureInsideTheFragment() throws Exception {
    when(backendApiClient.get(eq("/api/v1/connected-apps"), anyTypeRef()))
        .thenThrow(new BackendServiceException("backend down", null, 503));

    mockMvc
        .perform(get("/connected-apps").param("fragment", "apps"))
        .andExpect(status().isOk())
        .andExpect(model().attribute("error", "connectedApps.error.load"))
        .andExpect(content().string(containsString("class=\"alert alert-danger\"")))
        .andExpect(content().string(not(containsString("id=\"ca-empty\""))));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aClientDisconnectIsRelayed() throws Exception {
    mockMvc
        .perform(
            delete("/connected-apps/versekit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf()))
        .andExpect(status().isNoContent());

    verify(backendApiClient).delete("/api/v1/connected-apps/{clientId}", Void.class, "versekit");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void anUndoIsRelayedAndItsResultComesBack() throws Exception {
    when(backendApiClient.postWithin(
            eq("/api/v1/connected-apps/{clientId}/undo"),
            any(ExchangeUndoRequestDto.class),
            eq(ExchangeUndoResultDto.class),
            eq(BackendApiClient.EDGE_RESPONSE_BUDGET),
            eq("versekit")))
        .thenReturn(
            new ExchangeUndoResultDto(
                2,
                List.of(
                    new ExchangeUndoResultDto.Skipped("STOCK", "Laranite", "CHANGED_AFTERWARDS")),
                List.of("Cargo"),
                1,
                List.of(),
                0,
                List.of(),
                0,
                1));

    mockMvc
        .perform(
            post("/connected-apps/versekit/undo")
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"since\":\"2026-09-27T10:00:00Z\"}")
                .with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(2))
        .andExpect(jsonPath("$.endedShares").value(1))
        .andExpect(jsonPath("$.skipped[0].reason").value("CHANGED_AFTERWARDS"))
        .andExpect(jsonPath("$.inactiveLoadouts[0]").value("Cargo"));

    verify(backendApiClient)
        .postWithin(
            eq("/api/v1/connected-apps/{clientId}/undo"),
            eq(new ExchangeUndoRequestDto(Instant.parse("2026-09-27T10:00:00Z"))),
            eq(ExchangeUndoResultDto.class),
            eq(BackendApiClient.EDGE_RESPONSE_BUDGET),
            eq("versekit"));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void whatAnUndoLeftOut_isNamedByTheSlotsOfTheLoadoutPage() throws Exception {
    SlotStep turret =
        new SlotStep(
            "hardpoint_remote_top",
            new SlotName(LoadoutSlotKind.TURRET, List.of(SlotPosition.TOP), null),
            null);
    SlotStep gun =
        new SlotStep(
            "hardpoint_remote_top/gun_02",
            new SlotName(LoadoutSlotKind.WEAPON_GUN, List.of(), 2),
            null);
    when(backendApiClient.postWithin(
            eq("/api/v1/connected-apps/{clientId}/undo"),
            any(ExchangeUndoRequestDto.class),
            eq(ExchangeUndoResultDto.class),
            eq(BackendApiClient.EDGE_RESPONSE_BUDGET),
            eq("versekit")))
        .thenReturn(
            new ExchangeUndoResultDto(
                1,
                List.of(),
                List.of(),
                0,
                List.of(
                    new LeftOutItem("Escort", gun.path(), "Badger", null, List.of(turret, gun)),
                    new LeftOutItem("Escort", "hardpoint_gone", "Badger", null, List.of()),
                    new LeftOutItem("Escort", null, "Twilight", null, List.of())),
                3,
                List.of(),
                0,
                0));

    undo("de")
        .andExpect(
            jsonPath("$.leftOut[0].slot").value("Ferngesteuerter Turm Oberseite › Waffenplatz 2"))
        .andExpect(jsonPath("$.leftOut[1].slot").value("hardpoint_gone"))
        .andExpect(jsonPath("$.leftOut[2].part").value("Twilight"))
        .andExpect(jsonPath("$.leftOutTotal").value(3));
    undo("en").andExpect(jsonPath("$.leftOut[0].slot").value("Remote turret top › Weapon mount 2"));
  }

  private ResultActions undo(String language) throws Exception {
    return mockMvc
        .perform(
            post("/connected-apps/versekit/undo")
                .param("lang", language)
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"since\":\"2026-09-27T10:00:00Z\"}")
                .with(csrf()))
        .andExpect(status().isOk());
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void anUndoRefusedBesideAnotherOne_reachesTheMemberWithItsOwnText() throws Exception {
    String text = "Another undo is still running.";
    when(backendApiClient.postWithin(
            eq("/api/v1/connected-apps/{clientId}/undo"),
            any(ExchangeUndoRequestDto.class),
            eq(ExchangeUndoResultDto.class),
            eq(BackendApiClient.EDGE_RESPONSE_BUDGET),
            eq("versekit")))
        .thenThrow(
            new BackendServiceException(
                "refused", null, 409, "EXCHANGE_UNDO_RUNNING", null, List.of(), text));

    mockMvc
        .perform(
            post("/connected-apps/versekit/undo")
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"since\":\"2026-09-27T10:00:00Z\"}")
                .with(csrf()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EXCHANGE_UNDO_RUNNING"))
        .andExpect(jsonPath("$.detail").value(text));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void thePageOffersTheUndoForEachApplication() throws Exception {
    stubApps();

    mockMvc
        .perform(get("/connected-apps"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-ca-undo")))
        .andExpect(content().string(containsString("data-inactive-loadouts-title=\"")))
        .andExpect(content().string(containsString("data-unknown-title=\"")))
        .andExpect(content().string(containsString("id=\"ca-undo-modal\"")))
        .andExpect(content().string(containsString("id=\"ca-undo-result\"")));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMalformedClientIdNeverReachesTheBackend() throws Exception {
    mockMvc
        .perform(
            delete("/connected-apps/Not_A_Client")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf()))
        .andExpect(status().isBadRequest());

    verify(backendApiClient, never())
        .delete("/api/v1/connected-apps/{clientId}", Void.class, "Not_A_Client");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void anInstallationDisconnectIsRelayedAndABackend404ComesBack() throws Exception {
    when(backendApiClient.delete(
            "/api/v1/connected-apps/installations/{installationId}", Void.class, INSTALLATION))
        .thenThrow(new BackendServiceException("not mine", null, 404));

    mockMvc
        .perform(
            delete("/connected-apps/installations/" + INSTALLATION)
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf()))
        .andExpect(status().isNotFound());
  }
}
