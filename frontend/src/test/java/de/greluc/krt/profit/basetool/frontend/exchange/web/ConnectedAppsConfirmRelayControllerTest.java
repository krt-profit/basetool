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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeNameDto;
import de.greluc.krt.profit.basetool.frontend.exchange.client.ExchangeBackendClient;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppMassChangeRequestDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppMassChangeResultDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.IngestHandoffService;
import de.greluc.krt.profit.basetool.frontend.kernel.model.HandoffKind;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tests {@link ConnectedAppsConfirmRelayController} over HTTP (REQ-XCH-021): the script's load
 * consumes the handoff once and keeps the change set for the session, and the confirmation applies
 * exactly that change set once. What Redis keeps, and for how long, is in {@link
 * HeldMassChangeIntegrationTest}.
 */
class ConnectedAppsConfirmRelayControllerTest {

  private static final String HANDOFF = "h4ndoff_Id-0123456789";
  private static final String CONFIRM = "/api/v1/connected-apps/mass-changes/confirm";
  private static final String SUB = "44444444-4444-4444-4444-4444444440c9";
  private static final UUID POLARIS = UUID.fromString("55555555-5555-5555-5555-5555555550a1");
  private static final UUID KRAKEN = UUID.fromString("55555555-5555-5555-5555-5555555550a2");

  private final BackendApiClient backendApiClient = mock(BackendApiClient.class);
  private final IngestHandoffService handoffs = mock(IngestHandoffService.class);
  private final HeldMassChangeStore heldMassChanges = mock(HeldMassChangeStore.class);
  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    OidcUser member = mock(OidcUser.class);
    when(member.getSubject()).thenReturn(SUB);
    SecurityContextHolder.getContext()
        .setAuthentication(new TestingAuthenticationToken(member, null));
    mockMvc =
        MockMvcBuilders.standaloneSetup(
                new ConnectedAppsConfirmRelayController(
                    handoffs, new ExchangeBackendClient(backendApiClient), heldMassChanges))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();
    when(handoffs.consume(any(), any(), any(), any())).thenReturn(Optional.empty());
    Map<String, ConnectedAppMassChangeRequestDto> kept = new HashMap<>();
    when(heldMassChanges.keep(eq(SUB), anyString(), any()))
        .thenAnswer(call -> {
          ConnectedAppMassChangeRequestDto request = call.getArgument(2);
          kept.put(call.getArgument(1), request);
          return request
              .stagedAt()
              .plus(HeldMassChangeStore.STAGING_LIFETIME)
              .isAfter(Instant.now());
        });
    when(heldMassChanges.read(eq(SUB), anyString()))
        .thenAnswer(call -> kept.get(call.<String>getArgument(1)));
    when(heldMassChanges.take(eq(SUB), anyString()))
        .thenAnswer(call -> kept.remove(call.<String>getArgument(1)));
  }

  @AfterEach
  void signOut() {
    SecurityContextHolder.clearContext();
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
    when(handoffs.consume(eq(SUB), eq(HANDOFF), eq(HandoffKind.MASS_CHANGE), any()))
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

  /**
   * The session outlives the staging lifetime by far, so it holds the id of an opened change set
   * and nothing a member or an application wrote.
   *
   * @throws Exception if a request fails
   */
  @Test
  void theSessionHoldsNothingOfTheChangeSetButItsId() throws Exception {
    stubStaged(Instant.now());
    MockHttpSession session = new MockHttpSession();

    step("load", session);

    assertThat(Collections.list(session.getAttributeNames()))
        .anySatisfy(name -> assertThat(name + session.getAttribute(name)).contains(HANDOFF))
        .allSatisfy(name ->
            assertThat(name + session.getAttribute(name)).doesNotContain("ops", "versekit"));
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
  void anExpiredHandoffIsNotFound() throws Exception {
    when(handoffs.consume(eq(SUB), eq(HANDOFF), eq(HandoffKind.MASS_CHANGE), any()))
        .thenReturn(Optional.empty());

    step("load", new MockHttpSession()).andExpect(status().isNotFound());
  }

  @Test
  void aHandoffStagedLongerAgoThanTheLifetimeOrWithoutAStagingTimeIsNotLoaded() throws Exception {
    stubStaged(Instant.now().minus(HeldMassChangeStore.STAGING_LIFETIME));
    step("load", new MockHttpSession()).andExpect(status().isNotFound());

    stubStaged(null);
    step("load", new MockHttpSession()).andExpect(status().isNotFound());

    verify(backendApiClient, never()).postWithin(anyString(), any(), any(), any());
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
    when(handoffs.consume(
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
            .content(body));
  }
}
