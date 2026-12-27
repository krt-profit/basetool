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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.architecture.RepositoryPaths;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeNameDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppMassChangeRequestDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppMassChangeResultDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.IngestHandoffService;
import de.greluc.krt.profit.basetool.frontend.kernel.model.HandoffKind;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.json.JsonMapper;

/**
 * MVC test for {@link ConnectedAppsConfirmController} and {@link
 * ConnectedAppsConfirmRelayController} (REQ-XCH-021, ADR-0110): the page load never consumes the
 * handoff, the script's load consumes it once and keeps the change set in the session until its
 * staging lifetime runs out, and the confirmation applies exactly that change set once.
 */
@SpringBootTest
class ConnectedAppsConfirmControllerMvcTest {

  private static final String HANDOFF = "h4ndoff_Id-0123456789";
  private static final String CONFIRM = "/api/v1/connected-apps/mass-changes/confirm";
  private static final String SUB = "44444444-4444-4444-4444-4444444440c9";
  private static final UUID POLARIS = UUID.fromString("55555555-5555-5555-5555-5555555550a1");
  private static final UUID KRAKEN = UUID.fromString("55555555-5555-5555-5555-5555555550a2");

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private IngestHandoffService ingestHandoffService;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void thePageLoadHandsTheIdOnWithoutConsumingIt() throws Exception {
    mockMvc
        .perform(
            get("/connected-apps/confirm")
                .param("handoff", HANDOFF)
                .with(user("member").roles("KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(view().name("exchange/connected-apps-confirm"))
        .andExpect(model().attribute("pendingHandoffId", HANDOFF))
        .andExpect(content().string(containsString("data-handoff-id=\"" + HANDOFF + "\"")));

    verify(ingestHandoffService, never()).consume(anyString(), anyString(), any(), any());
  }

  /**
   * The page follows the form pattern (REQ-UI-027): its eyebrow leads back to the connected
   * applications, the confirmation sits on one card, and discarding comes before confirming.
   *
   * @throws Exception if the request fails
   */
  @Test
  void thePageLeadsBackThroughItsEyebrow() throws Exception {
    String html =
        mockMvc
            .perform(
                get("/connected-apps/confirm")
                    .param("handoff", HANDOFF)
                    .with(user("member").roles("KRT_MEMBER")))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern("class=\"page-eyebrow\" href=\"/connected-apps\"")
        .contains("class=\"form-layout card cac-card\"")
        .doesNotContain("hud-box")
        .doesNotContain("class=\"greeting");
    assertThat(html.indexOf("id=\"cac-discard\"")).isLessThan(html.indexOf("id=\"cac-confirm\""));
  }

  /**
   * The preview holds a labelled chip line for the loaner types a loaner batch hides, hidden until
   * the script fills it, with its label from the bundle (REQ-XCH-060).
   *
   * @throws Exception if the request fails
   */
  @Test
  void thePreviewHoldsTheLineOfHiddenLoanerTypes() throws Exception {
    String html =
        mockMvc
            .perform(
                get("/connected-apps/confirm")
                    .param("handoff", HANDOFF)
                    .param("lang", "en")
                    .locale(Locale.ENGLISH)
                    .with(user("member").roles("KRT_MEMBER")))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern("id=\"cac-hidden\" class=\"chip-line cac-hidden\"[^>]*\\shidden>")
        .containsPattern("class=\"chip-line__key\">Hides</span>");
    assertThat(html.indexOf("id=\"cac-summary\""))
        .isLessThan(html.indexOf("id=\"cac-hidden\""))
        .isGreaterThan(html.indexOf("id=\"cac-preview\""));
    assertThat(html.indexOf("id=\"cac-hidden\"")).isLessThan(html.indexOf("id=\"cac-discard\""));
  }

  /**
   * The page brings a text of its own on what can be taken back for every resource the backend can
   * hold back (REQ-XCH-021).
   *
   * @param language the page's language
   * @throws Exception if the request fails
   */
  @ParameterizedTest
  @ValueSource(strings = {"de", "en"})
  void thePageSaysForEveryResourceWhatCanBeTakenBack(String language) throws Exception {
    String html = page(language);
    List<String> resources = heldResources();

    assertThat(resources).hasSizeGreaterThanOrEqualTo(8).contains("loadout-notes");
    assertThat(resources)
        .allSatisfy(resource -> {
          assertThat(html).containsPattern("data-hint-" + resource + "=\"[^\"?]{20,}\"");
          assertThat(html).containsPattern("data-resource-" + resource + "=\"[^\"?]+\"");
        });
  }

  /**
   * A text promises no more than the undo of its resource keeps.
   *
   * @param resource the resource, as the backend spells it
   * @param undoable whether the undo covers it at all
   * @param lost what the text names as not coming back, or empty
   * @throws Exception if the request fails
   */
  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "blueprints      | true  | ''",
        "stock           | true  | Notizen und Materialb\u00f6rse-Angebote",
        "org-stock       | true  | Notizen, Materialb\u00f6rse-Angebote und Verkaufserl\u00f6se",
        "ships           | true  | Notizen und Freigaben von Loadouts",
        "loaners         | true  | Zuordnung zu Eins\u00e4tzen",
        "loadouts        | true  | Notizen, Freigaben und die Auswahl f\u00fcr Eins\u00e4tze",
        "loadout-notes   | false | Gel\u00f6schte und \u00fcberschriebene Notizen",
        "refinery-orders | true  | Eingelagerten Ertrag"
      })
  void theTextOfAResourcePromisesNoMoreThanItsUndoKeeps(
      String resource, boolean undoable, String lost) throws Exception {
    Matcher hint =
        Pattern.compile("data-hint-" + resource + "=\"([^\"]*)\"")
            .matcher(HtmlUtils.htmlUnescape(page("de").replace("&quot;", "'")));

    assertThat(hint.find()).isTrue();
    assertThat(hint.group(1)).contains(lost);
    assertThat(hint.group(1).startsWith("Du kannst die \u00c4nderung sp\u00e4ter"))
        .isEqualTo(undoable);
    assertThat(hint.group(1).startsWith("Das l\u00e4sst sich nicht zur\u00fccknehmen"))
        .isNotEqualTo(undoable);
  }

  /**
   * Reads how the backend spells the resources of a held-back change set from its source, since the
   * frontend holds no backend classes.
   *
   * @return the names
   * @throws IOException when the source cannot be read
   */
  private static @NotNull List<String> heldResources() throws IOException {
    String source =
        Files.readString(
            RepositoryPaths.resolve(
                "backend/src/main/java/de/greluc/krt/profit/basetool/backend/exchange/internal/"
                    + "ExchangeResource.java"));
    int start = source.indexOf("public String massChangeName()");
    assertThat(start).isPositive();
    String body = source.substring(start, source.indexOf("};", start));
    return Pattern.compile("-> \"([a-z-]+)\";")
        .matcher(body)
        .results()
        .map(match -> match.group(1))
        .toList();
  }

  private @NotNull String page(@NotNull String language) throws Exception {
    return mockMvc
        .perform(
            get("/connected-apps/confirm")
                .param("handoff", HANDOFF)
                .param("lang", language)
                .with(user("member").roles("KRT_MEMBER")))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  void aMalformedIdIsNotHandedOn() throws Exception {
    mockMvc
        .perform(
            get("/connected-apps/confirm")
                .param("handoff", "../x")
                .with(user("member").roles("KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(model().attribute("pendingHandoffId", org.hamcrest.Matchers.nullValue()))
        .andExpect(content().string(containsString("id=\"cac-box\"")))
        .andExpect(content().string(org.hamcrest.Matchers.not(containsString("../x"))));
  }

  @Test
  void theLoadConsumesOncePreviewsAndTheConfirmationAppliesThatChangeSetOnce() throws Exception {
    Instant stagedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    stubStaged(stagedAt);
    ConnectedAppMassChangeRequestDto expected = request(stagedAt);
    when(backendApiClient.postWithin(
            eq("/api/v1/connected-apps/mass-changes/preview"),
            eq(expected),
            eq(ConnectedAppMassChangeResultDto.class),
            any(Duration.class)))
        .thenReturn(
            new ConnectedAppMassChangeResultDto("VerseKit", "blueprints", true, 1, 0, 0, 0, null));
    when(backendApiClient.postWithin(
            eq(CONFIRM),
            eq(expected),
            eq(ConnectedAppMassChangeResultDto.class),
            any(Duration.class)))
        .thenReturn(
            new ConnectedAppMassChangeResultDto("VerseKit", "blueprints", false, 1, 0, 0, 0, null));
    MockHttpSession session = new MockHttpSession();

    step("load", session)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.clientName").value("VerseKit"))
        .andExpect(jsonPath("$.dryRun").value(true));
    step("apply", session).andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(1));
    step("apply", session).andExpect(status().isNotFound());

    verify(backendApiClient)
        .postWithin(
            eq(CONFIRM),
            eq(expected),
            eq(ConnectedAppMassChangeResultDto.class),
            any(Duration.class));
  }

  /**
   * A loaner batch's preview and confirmation hand the type of every loaner it hides on to the
   * page's script (REQ-XCH-060).
   *
   * @throws Exception if a request fails
   */
  @Test
  void theLoadAndTheConfirmationHandTheHiddenLoanerTypesOn() throws Exception {
    stubStaged(Instant.now().truncatedTo(ChronoUnit.MILLIS));
    ShipTypeNameDto polaris = new ShipTypeNameDto(POLARIS, "Polaris", null);
    ShipTypeNameDto kraken = new ShipTypeNameDto(KRAKEN, "Kraken", "Krake");
    when(backendApiClient.postWithin(
            eq("/api/v1/connected-apps/mass-changes/preview"),
            any(),
            eq(ConnectedAppMassChangeResultDto.class),
            any(Duration.class)))
        .thenReturn(
            new ConnectedAppMassChangeResultDto(
                "VerseKit", "loaners", true, 3, 0, 0, 0, List.of(kraken, polaris, polaris)));
    when(backendApiClient.postWithin(
            eq(CONFIRM), any(), eq(ConnectedAppMassChangeResultDto.class), any(Duration.class)))
        .thenReturn(
            new ConnectedAppMassChangeResultDto(
                "VerseKit", "loaners", false, 2, 0, 1, 0, List.of(polaris, polaris)));
    MockHttpSession session = new MockHttpSession();

    step("load", session)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hiddenLoaners.length()").value(3))
        .andExpect(jsonPath("$.hiddenLoaners[0].id").value(KRAKEN.toString()))
        .andExpect(jsonPath("$.hiddenLoaners[0].name").value("Kraken"))
        .andExpect(jsonPath("$.hiddenLoaners[0].nameDe").value("Krake"))
        .andExpect(jsonPath("$.hiddenLoaners[2].name").value("Polaris"));
    step("apply", session)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hiddenLoaners.length()").value(2))
        .andExpect(jsonPath("$.hiddenLoaners[1].id").value(POLARIS.toString()));
  }

  /**
   * A load that failed after the handoff was consumed can be retried: the session previews the
   * change set it keeps, which the confirmation then applies once.
   *
   * @throws Exception if a request fails
   */
  @Test
  void aRepeatedLoadPreviewsTheChangeSetThisSessionKeeps() throws Exception {
    Instant stagedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    stubStaged(stagedAt);
    ConnectedAppMassChangeRequestDto expected = request(stagedAt);
    when(backendApiClient.postWithin(
            eq("/api/v1/connected-apps/mass-changes/preview"),
            eq(expected),
            eq(ConnectedAppMassChangeResultDto.class),
            any(Duration.class)))
        .thenThrow(new BackendServiceException("timed out", null, 504))
        .thenReturn(
            new ConnectedAppMassChangeResultDto("VerseKit", "blueprints", true, 1, 0, 0, 0, null));
    MockHttpSession session = new MockHttpSession();

    step("load", session).andExpect(status().is5xxServerError());
    when(ingestHandoffService.consume(eq(SUB), eq(HANDOFF), eq(HandoffKind.MASS_CHANGE), any()))
        .thenReturn(Optional.empty());
    step("load", session)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.clientName").value("VerseKit"));
    step("load", new MockHttpSession()).andExpect(status().isNotFound());

    verify(backendApiClient, times(2))
        .postWithin(
            eq("/api/v1/connected-apps/mass-changes/preview"),
            eq(expected),
            eq(ConnectedAppMassChangeResultDto.class),
            any(Duration.class));
  }

  /**
   * A confirmation the backend refused with a {@code 409} wrote nothing, so the session keeps the
   * change set and the next confirmation applies it, once (REQ-XCH-021).
   *
   * @param code the problem code of the refusal
   * @throws Exception if a request fails
   */
  @ParameterizedTest
  @ValueSource(strings = {"PESSIMISTIC_LOCK", "HANGAR_LOANERS_BUSY", "OPTIMISTIC_LOCK"})
  void aConfirmationRefusedByAnotherWriteCanBeRepeated(String code) throws Exception {
    Instant stagedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    stubStaged(stagedAt);
    MockHttpSession session = new MockHttpSession();
    step("load", session);
    when(backendApiClient.postWithin(
            eq(CONFIRM),
            eq(request(stagedAt)),
            eq(ConnectedAppMassChangeResultDto.class),
            any(Duration.class)))
        .thenThrow(new BackendServiceException("held", null, 409, code, null, List.of(), "held"))
        .thenReturn(
            new ConnectedAppMassChangeResultDto("VerseKit", "blueprints", false, 1, 0, 0, 0, null));

    step("apply", session)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value(code));
    step("apply", session).andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(1));
    step("apply", session).andExpect(status().isNotFound());
  }

  /**
   * A confirmation without an answer may have been applied, so it is not offered again.
   *
   * @throws Exception if a request fails
   */
  @Test
  void aConfirmationWhoseOutcomeIsOpenIsNotRepeated() throws Exception {
    stubStaged(Instant.now().truncatedTo(ChronoUnit.MILLIS));
    MockHttpSession session = new MockHttpSession();
    step("load", session);
    when(backendApiClient.postWithin(eq(CONFIRM), any(), any(), any()))
        .thenThrow(new BackendServiceException("timed out", null, 504));

    step("apply", session).andExpect(status().is5xxServerError());
    step("apply", session).andExpect(status().isNotFound());

    verify(backendApiClient).postWithin(eq(CONFIRM), any(), any(), any());
  }

  @Test
  void aBrowserSuppliedChangeSetOrStagingTimeIsNeverBelieved() throws Exception {
    Instant stagedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    stubStaged(stagedAt);
    MockHttpSession session = new MockHttpSession();
    when(backendApiClient.postWithin(
            anyString(), any(), eq(ConnectedAppMassChangeResultDto.class), any(Duration.class)))
        .thenReturn(
            new ConnectedAppMassChangeResultDto("VerseKit", "blueprints", true, 1, 0, 0, 0, null));
    String hostile =
        "{\"handoffId\":\""
            + HANDOFF
            + "\",\"clientId\":\"other\",\"installationKey\":\"x\",\"resource\":\"stock\","
            + "\"changeSet\":\"{\\\"ops\\\":[]}\",\"stagedAt\":\""
            + Instant.now().plusSeconds(3600)
            + "\"}";

    stepWith("load", session, hostile).andExpect(status().isOk());
    stepWith("apply", session, hostile).andExpect(status().isOk());

    verify(backendApiClient)
        .postWithin(
            eq(CONFIRM),
            eq(request(stagedAt)),
            eq(ConnectedAppMassChangeResultDto.class),
            any(Duration.class));
  }

  @Test
  void aBrowserSuppliedFreshStagingTimeDoesNotRescueAnExpiredKeptChangeSet() throws Exception {
    MockHttpSession session = new MockHttpSession();
    Instant stale =
        Instant.now().minus(ConnectedAppsConfirmRelayController.STAGING_LIFETIME).minusSeconds(1);
    session.setAttribute(
        ConnectedAppsConfirmRelayController.SESSION_KEY,
        new HashMap<>(
            Map.of(HANDOFF, JsonMapper.builder().build().writeValueAsString(request(stale)))));

    stepWith(
            "apply",
            session,
            "{\"handoffId\":\"" + HANDOFF + "\",\"stagedAt\":\"" + Instant.now() + "\"}")
        .andExpect(status().isNotFound());

    verify(backendApiClient, never()).postWithin(anyString(), any(), any(), any());
  }

  @Test
  void nothingIsAppliedWithoutALoadOrAfterADiscard() throws Exception {
    MockHttpSession session = new MockHttpSession();
    step("apply", session).andExpect(status().isNotFound());

    stubStaged(Instant.now());
    step("load", session);
    step("discard", session).andExpect(status().isNoContent());
    step("apply", session).andExpect(status().isNotFound());

    verify(backendApiClient, never()).postWithin(eq(CONFIRM), any(), any(), any());
  }

  @Test
  void thePageCarriesTheTextForAKeyThatStandsForAnotherChangeSet() throws Exception {
    mockMvc
        .perform(
            get("/connected-apps/confirm")
                .param("handoff", HANDOFF)
                .param("lang", "en")
                .with(user("member").roles("KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-key-reused=\"Nothing was changed: ")));
  }

  @Test
  void anExpiredHandoffIsNotFound() throws Exception {
    when(ingestHandoffService.consume(eq(SUB), eq(HANDOFF), eq(HandoffKind.MASS_CHANGE), any()))
        .thenReturn(Optional.empty());

    step("load", new MockHttpSession()).andExpect(status().isNotFound());
  }

  @Test
  void aHandoffStagedLongerAgoThanTheLifetimeOrWithoutAStagingTimeIsNotLoaded() throws Exception {
    stubStaged(Instant.now().minus(ConnectedAppsConfirmRelayController.STAGING_LIFETIME));
    step("load", new MockHttpSession()).andExpect(status().isNotFound());

    stubStaged(null);
    step("load", new MockHttpSession()).andExpect(status().isNotFound());

    verify(backendApiClient, never()).postWithin(anyString(), any(), any(), any());
  }

  @Test
  void aKeptChangeSetExpiresWithItsStagingLifetime() throws Exception {
    MockHttpSession session = new MockHttpSession();
    Instant stale =
        Instant.now().minus(ConnectedAppsConfirmRelayController.STAGING_LIFETIME).minusSeconds(1);
    session.setAttribute(
        ConnectedAppsConfirmRelayController.SESSION_KEY,
        new HashMap<>(
            Map.of(HANDOFF, JsonMapper.builder().build().writeValueAsString(request(stale)))));

    step("apply", session).andExpect(status().isNotFound());

    verify(backendApiClient, never()).postWithin(anyString(), any(), any(), any());
    assertThat((Map<?, ?>) session.getAttribute(ConnectedAppsConfirmRelayController.SESSION_KEY))
        .isEmpty();
  }

  @Test
  void loadingAnotherBatchDropsTheExpiredOnesKept() throws Exception {
    MockHttpSession session = new MockHttpSession();
    Instant stale =
        Instant.now().minus(ConnectedAppsConfirmRelayController.STAGING_LIFETIME).minusSeconds(1);
    session.setAttribute(
        ConnectedAppsConfirmRelayController.SESSION_KEY,
        new HashMap<>(
            Map.of("older", JsonMapper.builder().build().writeValueAsString(request(stale)))));
    stubStaged(Instant.now());

    step("load", session);

    Map<?, ?> kept =
        (Map<?, ?>) session.getAttribute(ConnectedAppsConfirmRelayController.SESSION_KEY);
    assertThat(kept.keySet().stream().map(String::valueOf).toList()).containsExactly(HANDOFF);
  }

  /**
   * Builds the change set the page hands to the backend for the stubbed handoff.
   *
   * @param stagedAt when the gateway staged it
   * @return the request
   */
  private static @NotNull ConnectedAppMassChangeRequestDto request(@NotNull Instant stagedAt) {
    return new ConnectedAppMassChangeRequestDto(
        "versekit",
        "key-1",
        "blueprints",
        "{\"ops\":[{\"op\":\"remove\",\"key\":\"k\"}]}",
        stagedAt,
        "key-of-the-request");
  }

  /**
   * Stubs the gateway's staged change set for the test member.
   *
   * @param stagedAt when the gateway staged it, or {@code null} for a document without the time
   */
  private void stubStaged(@Nullable Instant stagedAt) {
    when(ingestHandoffService.consume(
            eq(SUB),
            eq(HANDOFF),
            eq(HandoffKind.MASS_CHANGE),
            eq(ConnectedAppsConfirmRelayController.StagedMassChange.class)))
        .thenReturn(
            Optional.of(
                new ConnectedAppsConfirmRelayController.StagedMassChange(
                    "versekit",
                    "key-1",
                    "blueprints",
                    JsonMapper.builder()
                        .build()
                        .readTree("{\"ops\":[{\"op\":\"remove\",\"key\":\"k\"}]}"),
                    stagedAt,
                    "key-of-the-request")));
  }

  private ResultActions step(@NotNull String step, @NotNull MockHttpSession session)
      throws Exception {
    return stepWith(step, session, "{\"handoffId\":\"" + HANDOFF + "\"}");
  }

  private ResultActions stepWith(
      @NotNull String step, @NotNull MockHttpSession session, @NotNull String body)
      throws Exception {
    return mockMvc.perform(
        post("/connected-apps/confirm/" + step)
            .session(session)
            .header("X-Requested-With", "XMLHttpRequest")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body)
            .with(member())
            .with(csrf()));
  }

  private static org.springframework.security.test.web.servlet.request
          .SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor
      member() {
    return oidcLogin()
        .idToken(token -> token.subject(SUB))
        .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"));
  }
}
