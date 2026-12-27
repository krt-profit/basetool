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

package de.greluc.krt.profit.basetool.frontend.mission.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyClass;
import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.FrequencyTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.JobTypeDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.LayoutContextLoader.MeLayoutResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.MaterialReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.AddCrewRequest;
import de.greluc.krt.profit.basetool.frontend.mission.model.AddCustomFrequencyRequest;
import de.greluc.krt.profit.basetool.frontend.mission.model.AddExternalParticipantRequest;
import de.greluc.krt.profit.basetool.frontend.mission.model.AddFrequencyRequest;
import de.greluc.krt.profit.basetool.frontend.mission.model.AddUnitRequest;
import de.greluc.krt.profit.basetool.frontend.mission.model.CreateMissionRequest;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionCrewDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionFinanceTotalsDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionFrequencyDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionShipDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionTemplatePlan;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.UpdateCustomFrequencyRequest;
import de.greluc.krt.profit.basetool.frontend.mission.model.UpdateMissionOwnerRequest;
import de.greluc.krt.profit.basetool.frontend.support.LayoutResponses;
import de.greluc.krt.profit.basetool.frontend.support.StarmapPlaces;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class MissionPageControllerMvcTest {

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean
  private org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
      clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(backendApiClient.get(
            "/api/v1/me/capabilities",
            de.greluc.krt.profit.basetool.frontend.kernel.model.CapabilitiesResponse.class))
        .thenReturn(
            de.greluc.krt.profit.basetool.frontend.support.LayoutResponses.missionManager());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void createMission_WithEmptyDescription_ShouldSucceed() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.post(any(String.class), any(), Mockito.eq(MissionDto.class)))
        .thenReturn(minimalMission(missionId));

    mockMvc
        .perform(
            post("/missions")
                .param("name", "Test Mission")
                .param("description", "")
                .param("status", "PLANNED")
                .param("plannedStartTime", "2026-02-10T10:00")
                .param("plannedEndTime", "2026-02-10T12:00")
                .with(csrf()))
        .andExpect(status().is3xxRedirection())
        .andDo(org.springframework.test.web.servlet.result.MockMvcResultHandlers.print())
        .andExpect(redirectedUrl("/missions/" + missionId + "?tab=verw"));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void createMission_parsesTheGoalAndStepCarriersIntoTheCreateRequest() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.post(any(String.class), any(), Mockito.eq(MissionDto.class)))
        .thenReturn(minimalMission(missionId));

    mockMvc
        .perform(
            post("/missions")
                .param("name", "Test Mission")
                .param("status", "PLANNED")
                .param("plannedStartTime", "2026-02-10T10:00")
                .param("plannedEndTime", "2026-02-10T12:00")
                .param("objectivesJson", "[{\"title\":\"Erz\",\"kind\":\"PRIMARY\"}]")
                .param("stepsJson", "[{\"title\":\"Sammeln\",\"meta\":\"20:00\"}]")
                .with(csrf()))
        .andExpect(redirectedUrl("/missions/" + missionId + "?tab=verw"));

    org.mockito.ArgumentCaptor<
            de.greluc.krt.profit.basetool.frontend.mission.model.CreateMissionRequest>
        sent =
            org.mockito.ArgumentCaptor.forClass(
                de.greluc.krt.profit.basetool.frontend.mission.model.CreateMissionRequest.class);
    verify(backendApiClient).post(eq("/api/v1/missions"), sent.capture(), eq(MissionDto.class));
    assertThat(sent.getValue().objectives())
        .containsExactly(
            new de.greluc.krt.profit.basetool.frontend.mission.model.CreateMissionRequest
                .NewObjective("Erz", "PRIMARY"));
    assertThat(sent.getValue().steps())
        .containsExactly(
            new de.greluc.krt.profit.basetool.frontend.mission.model.CreateMissionRequest.NewStep(
                "Sammeln", "20:00"));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void createMission_aCarrierWithAnUnknownKeyFailsInsteadOfDroppingTheValue() throws Exception {
    mockMvc
        .perform(
            post("/missions")
                .param("name", "Test Mission")
                .param("status", "PLANNED")
                .param("plannedStartTime", "2026-02-10T10:00")
                .param("plannedEndTime", "2026-02-10T12:00")
                .param("objectivesJson", "[{\"titel\":\"Erz\",\"kind\":\"PRIMARY\"}]")
                .with(csrf()))
        .andExpect(redirectedUrl("/missions/new"));
    verify(backendApiClient, never()).post(eq("/api/v1/missions"), any(), eq(MissionDto.class));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void createMissionAjaxRelaysTheTypedStaleConflictAndTheNormalDestination() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID templateId = UUID.randomUUID();
    when(backendApiClient.post(eq("/api/v1/missions"), any(), eq(MissionDto.class)))
        .thenThrow(
            new BackendServiceException(
                "Stale template", null, 409, "MISSION_TEMPLATE_STALE", null, List.of(), null))
        .thenReturn(minimalMission(missionId));
    var draft =
        post("/missions/ajax")
            .param("name", "Draft mission")
            .param("status", "PLANNED")
            .param("unitsJson", "[{\"name\":\"Pathfinder\",\"highValueUnit\":false}]")
            .with(csrf());
    mockMvc
        .perform(draft.param("templateId", templateId.toString()).param("templateVersion", "1"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MISSION_TEMPLATE_STALE"));
    mockMvc
        .perform(
            post("/missions/ajax")
                .param("name", "Draft mission")
                .param("status", "PLANNED")
                .param("unitsJson", "[{\"name\":\"Pathfinder\",\"highValueUnit\":false}]")
                .with(csrf()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.targetUrl").value("/missions/" + missionId + "?tab=verw"));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void createMissionAjaxForwardsTheTypedAndCustomDraftFrequencies() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID typeId = UUID.randomUUID();
    when(backendApiClient.post(eq("/api/v1/missions"), any(), eq(MissionDto.class)))
        .thenReturn(minimalMission(missionId));

    mockMvc
        .perform(
            post("/missions/ajax")
                .param("name", "Draft mission")
                .param("status", "PLANNED")
                .param(
                    "frequenciesJson",
                    "[{\"frequencyTypeId\":\""
                        + typeId
                        + "\",\"name\":null,\"value\":123.45},"
                        + "{\"frequencyTypeId\":null,\"name\":\"Ground\",\"value\":7}]")
                .with(csrf()))
        .andExpect(status().isCreated());

    ArgumentCaptor<Object> body = ArgumentCaptor.forClass(Object.class);
    verify(backendApiClient).post(eq("/api/v1/missions"), body.capture(), eq(MissionDto.class));
    assertThat(body.getValue())
        .isInstanceOfSatisfying(
            CreateMissionRequest.class,
            request ->
                assertThat(request.plannedFrequencies())
                    .containsExactly(
                        new MissionTemplatePlan.Frequency(typeId, null, new BigDecimal("123.45")),
                        new MissionTemplatePlan.Frequency(null, "Ground", new BigDecimal("7"))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_ShouldRenderWithoutErrors() throws Exception {
    UUID missionId = UUID.randomUUID();

    MissionDto mission = minimalMission(missionId);
    when(backendApiClient.get(LayoutResponses.PATH, MeLayoutResponse.class))
        .thenReturn(
            new MeLayoutResponse(null, null, List.of(), LayoutResponses.missionManager(), 0L));

    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);

    mockMvc
        .perform(get("/missions/" + missionId))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail"))
        .andExpect(content().string(containsString("mission-head-sticky")))
        .andExpect(
            content().string(containsString("/mission-templates?sourceMissionId=" + missionId)))
        .andExpect(content().string(containsString("facts-bar")))
        .andExpect(content().string(containsString("role=\"tablist\"")))
        .andExpect(content().string(containsString("id=\"pane-ueb\"")))
        .andExpect(content().string(containsString("id=\"pane-crew\"")))
        .andExpect(content().string(containsString("id=\"pane-fin\"")))
        .andExpect(content().string(containsString("id=\"pane-verw\"")))
        .andExpect(content().string(containsString("role=\"tabpanel\"")))
        .andExpect(content().string(containsString("id=\"board-pool\"")))
        .andExpect(content().string(not(containsString("mission-columns-container"))))
        .andExpect(content().string(not(containsString("vertical-title"))));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void missionDetail_asMember_fetchesFinanceLedger() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(minimalMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);

    mockMvc
        .perform(get("/missions/" + missionId))
        .andExpect(status().isOk())
        .andExpect(content().string(not(containsString("sourceMissionId="))));

    verify(backendApiClient)
        .get(
            eq("/api/v1/missions/{id}/finance-entries/summary"),
            eq(MissionFinanceTotalsDto.class),
            eq(missionId));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_rendersAblaufChecklistAndEditor_whenStepsPresent() throws Exception {
    UUID missionId = UUID.randomUUID();
    var step1 =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionStepDto(
            UUID.randomUUID(), "Briefing", "TS 19:30", true, 0);
    var step2 =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionStepDto(
            UUID.randomUUID(), "Mining", null, false, 1);

    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(missionWithSteps(missionId, java.util.List.of(step1, step2)));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);

    mockMvc
        .perform(get("/missions/" + missionId))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("class=\"ablauf\"")))
        .andExpect(content().string(containsString("Briefing")))
        .andExpect(content().string(containsString("Mining")))
        .andExpect(content().string(containsString("step--done")))
        .andExpect(content().string(containsString("step--now")))
        .andExpect(content().string(containsString("data-trigger=\"mission-toggle-step\"")))
        .andExpect(content().string(containsString("Mission auf einen Blick")))
        .andExpect(content().string(containsString("class=\"ziele\"")))
        .andExpect(content().string(containsString("Janalite sammeln")))
        .andExpect(content().string(containsString("id=\"mission-step-list\"")))
        .andExpect(content().string(containsString("id=\"mission-objective-list\"")))
        .andExpect(content().string(containsString("name=\"meetingPoint\"")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_omitsEmptyGoalAndProcedureTiles_andOpensDescription() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(minimalMission(missionId, "**Briefing** folgt."));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);

    mockMvc
        .perform(get("/missions/" + missionId))
        .andExpect(status().isOk())
        .andExpect(content().string(not(containsString("class=\"ablauf\""))))
        .andExpect(content().string(not(containsString("class=\"ziele\""))))
        .andExpect(content().string(not(containsString("Noch keine Ziele"))))
        .andExpect(content().string(not(containsString("Noch keine Schritte"))))
        .andExpect(content().string(containsString("id=\"mission-step-list\"")))
        .andExpect(content().string(containsString("id=\"mission-objective-list\"")))
        .andExpect(content().string(containsString("<details class=\"more\" open")));
  }

  /**
   * Builds an editable {@link MissionDto} with the given Ablauf steps, one goal and a meeting
   * point, so the step, goal and at-a-glance sections render (REQ-MISSION-009/-019).
   *
   * @param missionId the id to stamp on the mission
   * @param steps the Ablauf steps to render
   * @return a mission fixture with steps, one goal and a meeting point
   */
  private MissionDto missionWithSteps(
      UUID missionId,
      java.util.List<de.greluc.krt.profit.basetool.frontend.mission.model.MissionStepDto> steps) {
    de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto manager =
        new de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto(
            UUID.randomUUID(), "manager", null, "Test Manager", 0);
    return new MissionDto(
        missionId,
        "Test Mission",
        null,
        null,
        "ACTIVE",
        null,
        null,
        null,
        null,
        null,
        false,
        Collections.emptySet(),
        Collections.emptyList(),
        Collections.emptyList(),
        null,
        null,
        java.util.Set.of(manager),
        true,
        true,
        1L,
        1L,
        1L,
        1L,
        0,
        0,
        null,
        null,
        null,
        null,
        0L,
        steps,
        0L,
        java.util.List.of(
            new de.greluc.krt.profit.basetool.frontend.mission.model.MissionObjectiveDto(
                UUID.randomUUID(),
                "Janalite sammeln",
                de.greluc.krt.profit.basetool.frontend.mission.model.MissionObjectiveKind.PRIMARY,
                0)),
        0L,
        "ARC-L1",
        null);
  }

  /**
   * Builds a minimal editable {@link MissionDto} with empty collections, one manager and no
   * description.
   *
   * @param missionId the id to stamp on the mission
   * @return a minimal mission fixture with no description
   */
  private MissionDto minimalMission(UUID missionId) {
    return minimalMission(missionId, null);
  }

  /**
   * Builds a minimal {@link MissionDto} with the given Markdown description and empty goals and
   * steps.
   *
   * @param missionId the id to stamp on the mission
   * @param description the Markdown description, or {@code null} for none
   * @return a minimal mission fixture with the given description
   */
  private MissionDto minimalMission(UUID missionId, String description) {
    de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto manager =
        new de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto(
            UUID.randomUUID(), "manager", null, "Test Manager", 0);
    return new MissionDto(
        missionId,
        "Test Mission",
        description,
        null,
        "PLANNED",
        null,
        null,
        null,
        null,
        null,
        false,
        Collections.emptySet(),
        Collections.emptyList(),
        Collections.emptyList(),
        null,
        null,
        java.util.Set.of(manager),
        true,
        true,
        1L,
        1L,
        1L,
        1L,
        0,
        0,
        null,
        null,
        null,
        null,
        0L,
        java.util.List.of(),
        0L,
        java.util.List.of(),
        0L,
        null,
        null);
  }

  /**
   * Stubs the member-only finance ledger list fetch to an empty page so a member-rendered
   * mission-detail page does not NPE on the absent finance payload. The sum and refinery fetches
   * are intentionally left unstubbed (the controller null-handles them).
   *
   * @param missionId the mission whose finance-entries fetch is stubbed
   */
  private void stubEmptyFinance(UUID missionId) {
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/finance-entries/summary"),
            eq(MissionFinanceTotalsDto.class),
            eq(missionId)))
        .thenReturn(
            new MissionFinanceTotalsDto(BigDecimal.ZERO, BigDecimal.ZERO, 0L, BigDecimal.ZERO, 0L));
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/finance-entries?size={size}"),
            anyTypeRef(),
            eq(missionId),
            eq(200)))
        .thenReturn(
            new PageResponse<>(Collections.emptyList(), 0, 200, 0, 0, Collections.emptyList()));
  }

  /**
   * Builds an editable {@link MissionDto} with the given participants and assigned units so the
   * crew board renders; all other collections are empty.
   *
   * @param missionId the id to stamp on the mission
   * @param participants the mission participants (source of {@code participantsById})
   * @param units the assigned units whose crew rows the board renders
   * @return a mission fixture with the given participants and units
   */
  private MissionDto missionWithUnitsAndParticipants(
      UUID missionId,
      java.util.Set<de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto>
          participants,
      java.util.List<de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto> units) {
    de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto manager =
        new de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto(
            UUID.randomUUID(), "manager", null, "Test Manager", 0);
    return new MissionDto(
        missionId,
        "Test Mission",
        null,
        null,
        "PLANNED",
        null,
        null,
        null,
        null,
        null,
        false,
        participants,
        units,
        Collections.emptyList(),
        null,
        null,
        java.util.Set.of(manager),
        true,
        true,
        1L,
        1L,
        1L,
        1L,
        0,
        0,
        null,
        null,
        null,
        null,
        0L,
        java.util.List.of(),
        0L,
        java.util.List.of(),
        0L,
        null,
        null);
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_crewWithUnresolvableParticipant_SuppressesGhostRow() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID realParticipantId = UUID.randomUUID();
    UUID missingParticipantId = UUID.randomUUID();
    UUID realCrewId = UUID.randomUUID();
    UUID ghostCrewId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto realParticipant =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            realParticipantId,
            null,
            "Real Crew",
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);
    de.greluc.krt.profit.basetool.frontend.mission.model.MissionCrewDto realCrew =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionCrewDto(
            realCrewId, realParticipantId, "Real Crew", null, null);
    de.greluc.krt.profit.basetool.frontend.mission.model.MissionCrewDto ghostCrew =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionCrewDto(
            ghostCrewId, missingParticipantId, "Ghost", null, null);
    de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto unit =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto(
            UUID.randomUUID(),
            "Alpha Unit",
            null,
            null,
            null,
            false,
            null,
            null,
            null,
            java.util.List.of(realCrew, ghostCrew));

    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(
            missionWithUnitsAndParticipants(
                missionId, java.util.Set.of(realParticipant), java.util.List.of(unit)));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);

    String html =
        mockMvc
            .perform(get("/missions/" + missionId))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html).as("crew board unit rendered").contains("Alpha Unit");
    assertThat(html)
        .as("resolvable crew member renders a person-row")
        .contains("data-crew-id=\"" + realCrewId + "\"");
    assertThat(html)
        .as("crew entry with an unresolvable participant renders no ghost person-row")
        .doesNotContain("data-crew-id=\"" + ghostCrewId + "\"");
  }

  /**
   * Verifies that each crew-board drop zone renders an idle hint and an armed hint describing the
   * click path, with its {@code aria-label} matching the idle text, in German and English.
   *
   * @throws Exception if the MockMvc exchange fails
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_CrewBoardZones_AdvertiseTheClickPathNotOnlyDrag() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto participant =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            participantId,
            null,
            "Pool Person",
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);
    de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto unit =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto(
            UUID.randomUUID(),
            "Alpha Unit",
            null,
            null,
            null,
            false,
            null,
            null,
            null,
            java.util.List.of());

    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(
            missionWithUnitsAndParticipants(
                missionId, java.util.Set.of(participant), java.util.List.of(unit)));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);

    String de =
        mockMvc
            .perform(get("/missions/" + missionId))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(de).as("idle hint rendered").contains("class=\"hint-idle\"");
    assertThat(de).as("armed hint rendered").contains("class=\"hint-armed\"");
    assertThat(de)
        .as("idle hint names the click path")
        .contains("Teilnehmer antippen, dann hierher tippen");
    assertThat(de).as("unit zone armed call to action").contains("Hier tippen, um zuzuweisen");
    assertThat(de)
        .as("pool zone armed call to action")
        .contains("Hier tippen, um die Zuweisung zu entfernen");
    assertThat(de)
        .as("zone aria-label carries the click path too")
        .contains("aria-label=\"Teilnehmer antippen, dann hierher tippen");
    assertThat(de).as("no unresolved crew-board message key").doesNotContain("??mission.crew.");

    String en =
        mockMvc
            .perform(get("/missions/" + missionId + "?lang=en"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(en)
        .as("English idle hint names the click path")
        .contains("Tap a participant, then tap here");
    assertThat(en).as("English unit zone armed call to action").contains("Tap here to assign");
    assertThat(en)
        .as("English pool zone armed call to action")
        .contains("Tap here to remove the assignment");
    assertThat(en).as("no unresolved crew-board message key").doesNotContain("??mission.crew.");
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_AsAuthenticated_ShouldShowParticipationColumn() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto participant =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            participantId,
            null,
            "P1",
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);

    MissionDto mission =
        new MissionDto(
            missionId,
            "Auth Mission",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            java.util.Set.of(participant),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            1,
            1,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Teilnahme (%)")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_ShouldRenderEditButtonWithCheckInTimes() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();

    java.time.Instant checkIn = java.time.Instant.parse("2026-02-10T09:30:00Z");
    java.time.Instant checkOut = java.time.Instant.parse("2026-02-10T11:45:00Z");

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto participant =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            participantId,
            null,
            "P1",
            null,
            null,
            null,
            null,
            checkIn,
            checkOut,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);

    MissionDto mission =
        new MissionDto(
            missionId,
            "Repro Mission",
            null,
            null,
            "RUNNING",
            null,
            null,
            java.time.Instant.parse("2026-02-10T09:00:00Z"),
            null,
            null,
            false,
            java.util.Set.of(participant),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            1,
            1,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-start-time=\"2026-02-10T09:30:00Z\"")))
        .andExpect(content().string(containsString("data-end-time=\"2026-02-10T11:45:00Z\"")))
        .andExpect(content().string(not(containsString("data-start-time-formatted=\"\""))))
        .andExpect(content().string(not(containsString("data-end-time-formatted=\"\""))))
        .andExpect(content().string(containsString("src=\"/js/mission/mission-detail.js\"")));
    assertThat(missionDetailModuleSource()).contains("krtSyncDatetimeSplitGroup");
  }

  /**
   * Reads the mission-detail page script ({@code static/js/mission/mission-detail.js} and its
   * parts) from the classpath, for script-content assertions.
   *
   * @return the UTF-8 source of all parts, concatenated in load order
   * @throws IOException if a classpath resource cannot be read
   */
  private static String missionDetailModuleSource() throws IOException {
    StringBuilder source = new StringBuilder();
    for (String part :
        List.of(
            "mission-detail.js",
            "mission-detail-modals.js",
            "mission-detail-participants.js",
            "mission-detail-actions.js",
            "mission-detail-tabs.js")) {
      try (var in =
          new org.springframework.core.io.ClassPathResource("static/js/mission/" + part)
              .getInputStream()) {
        source.append(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
      }
    }
    return source.toString();
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_LinkedRefineryOrder_RendersEndTimeForClientSideLocalZoneConversion()
      throws Exception {
    UUID missionId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderListDto order =
        new de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderListDto(
            UUID.randomUUID(),
            null,
            null,
            null,
            java.time.Instant.parse("2026-02-10T09:00:00Z"),
            120L,
            null,
            null,
            null,
            null,
            null,
            null,
            Collections.emptyList(),
            null,
            1L,
            null,
            null);
    long expectedEndsAtMillis = order.getEndsAt().toEpochMilli();

    MissionDto mission =
        new MissionDto(
            missionId,
            "Refinery TZ Mission",
            null,
            null,
            "RUNNING",
            null,
            null,
            null,
            null,
            null,
            false,
            Collections.emptySet(),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            0,
            0,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);
    when(backendApiClient.get(
            eq("/api/v1/refinery-orders?missionId={id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(List.of(order));

    mockMvc
        .perform(get("/missions/" + missionId))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-utc=\"" + expectedEndsAtMillis + "\"")))
        .andExpect(content().string(containsString("class=\"refinery-endsat-local\"")))
        .andExpect(content().string(containsString("10.02.2026 11:00 UTC")))
        .andExpect(content().string(containsString("src=\"/js/mission/mission-detail.js\"")));
    assertThat(missionDetailModuleSource()).contains("krtFormatLocalDateTime");
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_ShouldRenderParticipantsCounter_AsXSlashY() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID p1Id = UUID.randomUUID();
    UUID p2Id = UUID.randomUUID();
    UUID p3Id = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto p1 =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            p1Id,
            null,
            "P1",
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);
    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto p2 =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            p2Id,
            null,
            "P2",
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);
    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto p3 =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            p3Id,
            null,
            "P3",
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);

    MissionDto mission =
        new MissionDto(
            missionId,
            "Counter Mission",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            java.util.Set.of(p1, p2, p3),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            2,
            3,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("2/3")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void setMissionOwner_forwardsTheUserAndTheOwnershipVersionToTheVersionedEndpoint()
      throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    MissionDto refreshed = minimalMission(missionId);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(refreshed);

    mockMvc
        .perform(
            put("/missions/" + missionId + "/owner/ajax")
                .with(csrf())
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"" + userId + "\",\"version\":4}"))
        .andExpect(status().isOk());

    verify(backendApiClient)
        .put(
            "/api/v1/missions/{id}/owner",
            new UpdateMissionOwnerRequest(userId, 4L),
            Void.class,
            missionId);
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void setMissionOwner_staleOwnershipVersion_relaysTheConflictWithItsCode() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    when(backendApiClient.put(
            eq("/api/v1/missions/{id}/owner"), any(), eq(Void.class), eq(missionId)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
                "Conflict",
                null,
                409,
                "OPTIMISTIC_LOCK",
                null,
                java.util.List.of(),
                "Somebody changed it first"));

    mockMvc
        .perform(
            put("/missions/" + missionId + "/owner/ajax")
                .with(csrf())
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"" + userId + "\",\"version\":0}"))
        .andExpect(status().isConflict())
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code")
                .value("OPTIMISTIC_LOCK"));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void updatePayoutPreference_callsTheSlimEndpointAndAnswersWithTheParticipantRow()
      throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();
    MissionParticipantDto row = participant(participantId, null, 7L);
    when(backendApiClient.put(
            eq("/api/v1/missions/{id}/participants/{participantId}/payout-preference"),
            any(),
            eq(MissionParticipantDto.class),
            eq(missionId),
            eq(participantId)))
        .thenReturn(row);

    mockMvc
        .perform(
            post("/missions/" + missionId + "/participants/" + participantId + "/payout-preference")
                .with(csrf())
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"preference\":\"DONATE\"}"))
        .andExpect(status().isOk())
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.id")
                .value(participantId.toString()))
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.version")
                .value(7));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void setMissionOwner_WithInvalidUserId_ShouldReturn400() throws Exception {
    mockMvc
        .perform(
            put("/missions/" + UUID.randomUUID() + "/owner/ajax")
                .with(csrf())
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"not-a-uuid\",\"version\":0}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void addManager_WithInvalidIds_ShouldReturn400() throws Exception {
    mockMvc
        .perform(post("/missions/not-a-uuid/managers/not-a-uuid").with(csrf()))
        .andExpect(status().isBadRequest());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_AssetShapedPath_ShouldReturn404NotWarn400() throws Exception {
    mockMvc
        .perform(get("/missions/common-handlers.js"))
        .andExpect(status().isNotFound())
        .andExpect(view().name("error/error"));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_UndottedMalformedId_ShouldKeep400() throws Exception {
    mockMvc.perform(get("/missions/8bd4a2de")).andExpect(status().isBadRequest());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void updateActualTime_Success_ShouldReturn200WithRefreshedMission() throws Exception {
    UUID missionId = UUID.randomUUID();
    MissionDto current =
        new MissionDto(
            missionId,
            "M",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            Collections.emptySet(),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            0,
            0,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);
    MissionDto refreshed =
        new MissionDto(
            missionId,
            "M",
            null,
            null,
            "PLANNED",
            null,
            null,
            java.time.Instant.parse("2026-04-20T12:00:00Z"),
            null,
            null,
            false,
            Collections.emptySet(),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            2L,
            1L,
            1L,
            1L,
            0,
            0,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), eq(MissionDto.class), eq(missionId)))
        .thenReturn(current)
        .thenReturn(refreshed);
    when(backendApiClient.patch(
            eq("/api/v1/missions/{id}/schedule"), any(), eq(Void.class), eq(missionId)))
        .thenReturn(null);

    String body =
        "{\"field\":\"actualStartTime\",\"value\":\"2026-04-20T12:00:00Z\",\"version\":1}";
    mockMvc
        .perform(
            post("/missions/" + missionId + "/actual-time")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk());
  }

  @ParameterizedTest
  @ValueSource(strings = {"OPTIMISTIC_LOCK", "PESSIMISTIC_LOCK"})
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void updateActualTime_backendConflict_isRelayedAsItIs(String code) throws Exception {
    UUID missionId = UUID.randomUUID();
    MissionDto current =
        new MissionDto(
            missionId,
            "M",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            Collections.emptySet(),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            5L,
            1L,
            1L,
            1L,
            0,
            0,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), eq(MissionDto.class), eq(missionId)))
        .thenReturn(current);
    when(backendApiClient.patch(
            eq("/api/v1/missions/{id}/schedule"), any(), eq(Void.class), eq(missionId)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
                "Conflict", null, 409, code, null, java.util.List.of(), "backend detail"));

    String body = "{\"field\":\"actualEndTime\",\"value\":\"2026-04-20T13:00:00Z\",\"version\":1}";
    mockMvc
        .perform(
            post("/missions/" + missionId + "/actual-time")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value(code))
        .andExpect(jsonPath("$.detail").value("backend detail"));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void updateActualTime_InvalidField_ShouldReturn400() throws Exception {
    UUID missionId = UUID.randomUUID();
    String body = "{\"field\":\"unknownField\",\"value\":\"2026-04-20T13:00:00Z\",\"version\":1}";
    mockMvc
        .perform(
            post("/missions/" + missionId + "/actual-time")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isBadRequest());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void addManager_WithBackendError_ShouldPropagateStatus() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();

    when(backendApiClient.post(
            eq("/api/v1/missions/{missionUuid}/managers/{userUuid}"),
            eq(null),
            eq(Void.class),
            eq(missionId),
            eq(userId)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
                "Error", null, 400));

    mockMvc
        .perform(post("/missions/" + missionId + "/managers/" + userId).with(csrf()))
        .andExpect(status().isBadRequest());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void addOrUpdateFrequencyAjax_WithValidBody_ShouldReturn200() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID freqTypeId = UUID.randomUUID();
    MissionFrequencyDto[] slimResponse = {
      new MissionFrequencyDto(
          UUID.randomUUID(),
          new MissionFrequencyDto.FrequencyTypeRef(freqTypeId, "Tac"),
          null,
          new BigDecimal("123.45"),
          1L)
    };

    when(backendApiClient.post(
            eq("/api/v1/missions/{id}/frequencies"),
            eq(new AddFrequencyRequest(freqTypeId, new BigDecimal("123.45"))),
            eq(MissionFrequencyDto[].class),
            eq(missionId)))
        .thenReturn(slimResponse);

    String body = "{\"frequencyTypeId\":\"" + freqTypeId + "\",\"value\":123.45}";
    mockMvc
        .perform(
            put("/missions/" + missionId + "/frequencies/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString(freqTypeId.toString())));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void addOrUpdateFrequencyAjax_WithBackendError_ShouldPropagateStatus() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID freqTypeId = UUID.randomUUID();
    when(backendApiClient.post(
            eq("/api/v1/missions/{id}/frequencies"),
            any(),
            eq(MissionFrequencyDto[].class),
            eq(missionId)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
                "Conflict", null, 409));

    String body = "{\"frequencyTypeId\":\"" + freqTypeId + "\",\"value\":123.45}";
    mockMvc
        .perform(
            put("/missions/" + missionId + "/frequencies/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isConflict());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void deleteFrequencyAjax_Success_ShouldReturn200() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID freqId = UUID.randomUUID();
    when(backendApiClient.delete(
            eq("/api/v1/missions/{id}/frequencies/{frequencyId}"),
            eq(Void.class),
            eq(missionId),
            eq(freqId)))
        .thenReturn(null);

    mockMvc
        .perform(delete("/missions/" + missionId + "/frequencies/" + freqId + "/ajax").with(csrf()))
        .andExpect(status().isOk());
    verify(backendApiClient)
        .delete("/api/v1/missions/{id}/frequencies/{frequencyId}", Void.class, missionId, freqId);
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void addCustomFrequencyAjax_WithValidBody_ShouldReturn200() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID freqId = UUID.randomUUID();
    MissionFrequencyDto[] slimResponse = {
      new MissionFrequencyDto(freqId, null, "Recon", new BigDecimal("42.10"), 0L)
    };

    when(backendApiClient.post(
            eq("/api/v1/missions/{id}/frequencies/custom"),
            eq(new AddCustomFrequencyRequest("Recon", new BigDecimal("42.10"))),
            eq(MissionFrequencyDto[].class),
            eq(missionId)))
        .thenReturn(slimResponse);

    String body = "{\"name\":\"Recon\",\"value\":42.10}";
    mockMvc
        .perform(
            post("/missions/" + missionId + "/frequencies/custom/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Recon")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void updateCustomFrequencyAjax_WithValidBody_ShouldReturn200() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID freqId = UUID.randomUUID();
    MissionFrequencyDto[] slimResponse = {
      new MissionFrequencyDto(freqId, null, "Recon 2", new BigDecimal("43.00"), 1L)
    };

    when(backendApiClient.put(
            eq("/api/v1/missions/{id}/frequencies/custom/{frequencyId}"),
            eq(new UpdateCustomFrequencyRequest("Recon 2", new BigDecimal("43.00"), 0L)),
            eq(MissionFrequencyDto[].class),
            eq(missionId),
            eq(freqId)))
        .thenReturn(slimResponse);

    String body = "{\"name\":\"Recon 2\",\"value\":43.00,\"version\":0}";
    mockMvc
        .perform(
            put("/missions/" + missionId + "/frequencies/custom/" + freqId + "/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Recon 2")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void updateCustomFrequencyAjax_WithBackendConflict_ShouldPropagateStatus() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID freqId = UUID.randomUUID();
    when(backendApiClient.put(
            eq("/api/v1/missions/{id}/frequencies/custom/{frequencyId}"),
            any(),
            eq(MissionFrequencyDto[].class),
            eq(missionId),
            eq(freqId)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
                "Conflict", null, 409));

    String body = "{\"name\":\"Recon\",\"value\":42.10,\"version\":0}";
    mockMvc
        .perform(
            put("/missions/" + missionId + "/frequencies/custom/" + freqId + "/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isConflict());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void addUnitAjax_WithValidBody_ShouldReturn200() throws Exception {
    UUID missionId = UUID.randomUUID();
    MissionUnitDto[] slimResponse = {
      new MissionUnitDto(
          UUID.randomUUID(), "Alpha", null, null, null, false, null, null, 0L, List.of())
    };

    when(backendApiClient.post(
            eq("/api/v1/missions/{id}/units"),
            eq(new AddUnitRequest("Alpha", null, null, false, null, null, null)),
            eq(MissionUnitDto[].class),
            eq(missionId)))
        .thenReturn(slimResponse);

    String body = "{\"name\":\"Alpha\",\"highValueUnit\":false}";
    mockMvc
        .perform(
            post("/missions/" + missionId + "/units/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Alpha")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void updateUnitAjax_WithBackendConflict_ShouldReturn409() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    when(backendApiClient.put(
            eq("/api/v1/missions/{id}/units/{unitId}"),
            any(),
            eq(MissionUnitDto.class),
            eq(missionId),
            eq(unitId)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
                "Conflict", null, 409));

    String body = "{\"name\":\"Alpha\",\"highValueUnit\":false}";
    mockMvc
        .perform(
            put("/missions/" + missionId + "/units/" + unitId + "/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isConflict());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void deleteUnitAjax_Success_ShouldReturn204() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    when(backendApiClient.delete(
            eq("/api/v1/missions/{id}/units/{unitId}"), eq(Void.class), eq(missionId), eq(unitId)))
        .thenReturn(null);

    mockMvc
        .perform(delete("/missions/" + missionId + "/units/" + unitId + "/ajax").with(csrf()))
        .andExpect(status().isNoContent());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void addParticipantAjax_WithValidBody_ShouldReturn200() throws Exception {
    UUID missionId = UUID.randomUUID();
    MissionParticipantDto[] slimResponse = {participant(UUID.randomUUID(), "Guest-X", 0L)};

    when(backendApiClient.post(
            eq("/api/v1/missions/{id}/participants"),
            eq(new AddExternalParticipantRequest(null, "Guest-X", null, null, null, null)),
            eq(MissionParticipantDto[].class),
            eq(missionId)))
        .thenReturn(slimResponse);

    String body = "{\"guestName\":\"Guest-X\"}";
    mockMvc
        .perform(
            post("/missions/" + missionId + "/participants/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Guest-X")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void updateParticipantAjax_WithBackendConflict_ShouldReturn409() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();
    when(backendApiClient.put(
            eq("/api/v1/missions/{id}/participants/{participantId}"),
            any(),
            eq(MissionParticipantDto.class),
            eq(missionId),
            eq(participantId)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
                "Conflict", null, 409));

    String body = "{\"version\":1,\"comment\":\"test\"}";
    mockMvc
        .perform(
            put("/missions/" + missionId + "/participants/" + participantId + "/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isConflict());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void deleteParticipantAjax_Success_ShouldReturn204() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();
    when(backendApiClient.delete(
            eq("/api/v1/missions/{id}/participants/{participantId}"),
            eq(Void.class),
            eq(missionId),
            eq(participantId)))
        .thenReturn(null);

    mockMvc
        .perform(
            delete("/missions/" + missionId + "/participants/" + participantId + "/ajax")
                .with(csrf()))
        .andExpect(status().isNoContent());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void checkInParticipantAjax_Success_ShouldReturn200() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();
    MissionParticipantDto slimResponse = participant(participantId, null, 2L);
    when(backendApiClient.post(
            eq("/api/v1/missions/{id}/participants/{participantId}/check-in"),
            any(),
            eq(MissionParticipantDto.class),
            eq(missionId),
            eq(participantId)))
        .thenReturn(slimResponse);

    mockMvc
        .perform(
            post("/missions/" + missionId + "/participants/" + participantId + "/check-in/ajax")
                .with(csrf()))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString(participantId.toString())));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void checkOutParticipantAjax_WithBackendError_ShouldPropagateStatus() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();
    when(backendApiClient.post(
            eq("/api/v1/missions/{id}/participants/{participantId}/check-out"),
            any(),
            eq(MissionParticipantDto.class),
            eq(missionId),
            eq(participantId)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
                "Conflict", null, 409));

    mockMvc
        .perform(
            post("/missions/" + missionId + "/participants/" + participantId + "/check-out/ajax")
                .with(csrf()))
        .andExpect(status().isConflict());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void addCrewAjax_WithValidBody_ShouldReturn200() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();
    MissionCrewDto[] slimResponse = {
      new MissionCrewDto(UUID.randomUUID(), participantId, "Alice", 0L, java.util.Set.of())
    };

    when(backendApiClient.post(
            eq("/api/v1/missions/{id}/units/{unitId}/crew"),
            eq(new AddCrewRequest(participantId, List.of())),
            eq(MissionCrewDto[].class),
            eq(missionId),
            eq(unitId)))
        .thenReturn(slimResponse);

    String body = "{\"participantId\":\"" + participantId + "\",\"jobTypeIds\":[]}";
    mockMvc
        .perform(
            post("/missions/" + missionId + "/units/" + unitId + "/crew/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Alice")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void updateCrewAjax_WithBackendConflict_ShouldReturn409() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    UUID crewId = UUID.randomUUID();
    when(backendApiClient.put(
            eq("/api/v1/missions/{id}/units/{unitId}/crew/{crewId}"),
            any(),
            eq(MissionCrewDto.class),
            eq(missionId),
            eq(unitId),
            eq(crewId)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
                "Conflict", null, 409));

    String body = "{\"jobTypeIds\":[]}";
    mockMvc
        .perform(
            put("/missions/" + missionId + "/units/" + unitId + "/crew/" + crewId + "/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isConflict());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void deleteCrewAjax_Success_ShouldReturn204() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    UUID crewId = UUID.randomUUID();
    when(backendApiClient.delete(
            eq("/api/v1/missions/{id}/units/{unitId}/crew/{crewId}"),
            eq(Void.class),
            eq(missionId),
            eq(unitId),
            eq(crewId)))
        .thenReturn(null);

    mockMvc
        .perform(
            delete("/missions/" + missionId + "/units/" + unitId + "/crew/" + crewId + "/ajax")
                .with(csrf()))
        .andExpect(status().isNoContent());
  }

  @Test
  void missionDetail_AsMember_ShouldShowEditButtonForOwnParticipantEntry() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID memberUserId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.identity.model.UserDto memberUser =
        new de.greluc.krt.profit.basetool.frontend.identity.model.UserDto(
            memberUserId,
            "member1",
            "Member One",
            "Member One",
            "member@example.com",
            1,
            null,
            java.util.Set.of("KRT_MEMBER"),
            java.util.Set.of(),
            null,
            false,
            false,
            true,
            null,
            java.util.List.of(),
            1L,
            null,
            false);

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto participant =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            participantId,
            memberUser,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);

    MissionDto mission =
        new MissionDto(
            missionId,
            "Test Mission",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            java.util.Set.of(participant),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            false,
            false,
            1L,
            1L,
            1L,
            1L,
            1,
            1,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);

    de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<Object> emptyPage =
        new de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<>(
            Collections.emptyList(), 0, 0, 0, 0, Collections.emptyList());
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyClass())).thenReturn(null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);

    mockMvc
        .perform(
            get("/missions/" + missionId)
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.oidcLogin()
                        .idToken(token ->
                            token
                                .subject(memberUserId.toString())
                                .claim("preferred_username", "member1"))))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(containsString("class=\"btn btn-ghost btn-icon edit-participant-btn\"")));
  }

  @Test
  void missionDetail_AsMember_ShouldNotShowEditButtonForForeignParticipantEntry() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID loggedInUserId = UUID.randomUUID();
    UUID otherUserId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.identity.model.UserDto otherUser =
        new de.greluc.krt.profit.basetool.frontend.identity.model.UserDto(
            otherUserId,
            "other1",
            "Other One",
            "Other One",
            "other@example.com",
            1,
            null,
            java.util.Set.of("KRT_MEMBER"),
            java.util.Set.of(),
            null,
            false,
            false,
            true,
            null,
            java.util.List.of(),
            1L,
            null,
            false);

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto participant =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            participantId,
            otherUser,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);

    MissionDto mission =
        new MissionDto(
            missionId,
            "Test Mission",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            java.util.Set.of(participant),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            false,
            false,
            1L,
            1L,
            1L,
            1L,
            1,
            1,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);

    de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<Object> emptyPage2 =
        new de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<>(
            Collections.emptyList(), 0, 0, 0, 0, Collections.emptyList());
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage2);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage2);
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(emptyPage2);
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenReturn(emptyPage2);
    when(backendApiClient.get(anyString(), anyClass())).thenReturn(null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);

    mockMvc
        .perform(
            get("/missions/" + missionId)
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.oidcLogin()
                        .idToken(token ->
                            token
                                .subject(loggedInUserId.toString())
                                .claim("preferred_username", "member2"))))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    not(containsString("class=\"btn btn-ghost btn-icon edit-participant-btn\""))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void getUnassignedParticipantsAjax_ShouldReturn200WithList() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();
    List<MissionParticipantDto> response = List.of(participant(participantId, "Alice", 0L));

    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/participants/unassigned"), anyTypeRef(), eq(missionId)))
        .thenReturn(response);

    mockMvc
        .perform(get("/missions/" + missionId + "/participants/unassigned/ajax"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString(participantId.toString())));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void getUnassignedParticipantsAjax_WithBackendError_ShouldPropagateStatus() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/participants/unassigned"), anyTypeRef(), eq(missionId)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
                "Not Found", null, 404));

    mockMvc
        .perform(get("/missions/" + missionId + "/participants/unassigned/ajax"))
        .andExpect(status().isNotFound());
  }

  @Test
  void missionDetail_UnitShipPicker_OnlyOffersShipsOfRegisteredParticipants() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantUserId = UUID.randomUUID();
    UUID outsiderUserId = UUID.randomUUID();
    UUID participantShipId = UUID.randomUUID();
    UUID outsiderShipId = UUID.randomUUID();
    UUID shipTypeId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.identity.model.UserDto participantUser =
        new de.greluc.krt.profit.basetool.frontend.identity.model.UserDto(
            participantUserId,
            "pilot1",
            "Pilot One",
            "Pilot One",
            "pilot@example.com",
            1,
            null,
            java.util.Set.of("KRT_MEMBER"),
            java.util.Set.of(),
            null,
            false,
            false,
            true,
            null,
            java.util.List.of(),
            1L,
            null,
            false);
    de.greluc.krt.profit.basetool.frontend.identity.model.UserDto outsiderUser =
        new de.greluc.krt.profit.basetool.frontend.identity.model.UserDto(
            outsiderUserId,
            "outsider1",
            "Out Sider",
            "Out Sider",
            "outsider@example.com",
            1,
            null,
            java.util.Set.of("KRT_MEMBER"),
            java.util.Set.of(),
            null,
            false,
            false,
            true,
            null,
            java.util.List.of(),
            1L,
            null,
            false);

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto participant =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            UUID.randomUUID(),
            participantUser,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);

    de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto shipType =
        new de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto(
            shipTypeId, "Fighter", null, null, null, false);
    MissionShipDto participantShip =
        new MissionShipDto(participantShipId, shipType, referenceTo(participantUser), false);
    MissionShipDto outsiderShip =
        new MissionShipDto(outsiderShipId, shipType, referenceTo(outsiderUser), false);

    MissionDto mission =
        new MissionDto(
            missionId,
            "Test Mission",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            java.util.Set.of(participant),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            1,
            1,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);

    de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<Object> emptyPage =
        new de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<>(
            Collections.emptyList(), 0, 0, 0, 0, Collections.emptyList());
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyClass())).thenReturn(null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/unit-ship-options"), anyTypeRef(), eq(missionId)))
        .thenReturn(List.of(participantShip, outsiderShip));

    mockMvc
        .perform(
            get("/missions/" + missionId)
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.oidcLogin()
                        .idToken(token ->
                            token
                                .subject(participantUserId.toString())
                                .claim("preferred_username", "pilot1"))))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString(participantShipId.toString())))
        .andExpect(content().string(not(containsString(outsiderShipId.toString()))));
  }

  @Test
  void missionDetail_UnitShipPicker_KeepsAlreadyAssignedShipEvenIfOwnerNotParticipant()
      throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantUserId = UUID.randomUUID();
    UUID outsiderUserId = UUID.randomUUID();
    UUID participantShipId = UUID.randomUUID();
    UUID assignedShipId = UUID.randomUUID();
    UUID strayShipId = UUID.randomUUID();
    UUID shipTypeId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.identity.model.UserDto participantUser =
        new de.greluc.krt.profit.basetool.frontend.identity.model.UserDto(
            participantUserId,
            "pilot1",
            "Pilot One",
            "Pilot One",
            "pilot@example.com",
            1,
            null,
            java.util.Set.of("KRT_MEMBER"),
            java.util.Set.of(),
            null,
            false,
            false,
            true,
            null,
            java.util.List.of(),
            1L,
            null,
            false);
    de.greluc.krt.profit.basetool.frontend.identity.model.UserDto outsiderUser =
        new de.greluc.krt.profit.basetool.frontend.identity.model.UserDto(
            outsiderUserId,
            "outsider1",
            "Out Sider",
            "Out Sider",
            "outsider@example.com",
            1,
            null,
            java.util.Set.of("KRT_MEMBER"),
            java.util.Set.of(),
            null,
            false,
            false,
            true,
            null,
            java.util.List.of(),
            1L,
            null,
            false);

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto participant =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            UUID.randomUUID(),
            participantUser,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);

    de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto shipType =
        new de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto(
            shipTypeId, "Fighter", null, null, null, false);
    MissionShipDto participantShip =
        new MissionShipDto(participantShipId, shipType, referenceTo(participantUser), false);
    MissionShipDto assignedShip =
        new MissionShipDto(assignedShipId, shipType, referenceTo(outsiderUser), false);
    MissionShipDto strayShip =
        new MissionShipDto(strayShipId, shipType, referenceTo(outsiderUser), false);

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto assignedUnit =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto(
            UUID.randomUUID(),
            "Alpha",
            shipType,
            assignedShip,
            123.45,
            false,
            null,
            null,
            null,
            Collections.emptyList());

    MissionDto mission =
        new MissionDto(
            missionId,
            "Test Mission",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            java.util.Set.of(participant),
            List.of(assignedUnit),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            1,
            1,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);

    de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<Object> emptyPage =
        new de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<>(
            Collections.emptyList(), 0, 0, 0, 0, Collections.emptyList());
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyClass())).thenReturn(null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/unit-ship-options"), anyTypeRef(), eq(missionId)))
        .thenReturn(List.of(participantShip, assignedShip, strayShip));

    mockMvc
        .perform(
            get("/missions/" + missionId)
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.oidcLogin()
                        .idToken(token ->
                            token
                                .subject(participantUserId.toString())
                                .claim("preferred_username", "pilot1"))))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("value=\"" + participantShipId + "\"")))
        .andExpect(content().string(containsString("value=\"" + assignedShipId + "\"")))
        .andExpect(content().string(not(containsString("value=\"" + strayShipId + "\""))));
  }

  /**
   * Verifies that the overview "Funk" panel lists central and per-unit frequencies that carry a
   * value and omits empty ones; the {@code overview} fragment is requested directly.
   */
  @Test
  void missionOverviewFragment_ListsFrequenciesWithValue_OmitsEmptyOnes() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID befehlTypeId = UUID.randomUUID();
    UUID notfallTypeId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionFrequencyDto befehlFrequency =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionFrequencyDto(
            UUID.randomUUID(),
            new de.greluc.krt.profit.basetool.frontend.mission.model.MissionFrequencyDto
                .FrequencyTypeRef(befehlTypeId, "Befehl"),
            null,
            new java.math.BigDecimal("121.50"),
            1L);

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto alphaUnit =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto(
            UUID.randomUUID(),
            "Alpha",
            null,
            null,
            243.75,
            false,
            null,
            null,
            null,
            Collections.emptyList());
    de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto bravoUnit =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto(
            UUID.randomUUID(),
            "Bravo",
            null,
            null,
            null,
            false,
            null,
            null,
            null,
            Collections.emptyList());

    MissionDto mission =
        new MissionDto(
            missionId,
            "Freq Mission",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            Collections.emptySet(),
            List.of(alphaUnit, bravoUnit),
            List.of(befehlFrequency),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            0,
            0,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);

    de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<Object> emptyPage =
        new de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<>(
            Collections.emptyList(), 0, 0, 0, 0, Collections.emptyList());
    de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<FrequencyTypeDto>
        freqTypesPage =
            new de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<>(
                List.of(
                    new FrequencyTypeDto(befehlTypeId, "Befehl", null, true, 0, 0L),
                    new FrequencyTypeDto(notfallTypeId, "Notfall", null, true, 1, 0L)),
                0,
                2,
                2,
                1,
                Collections.emptyList());

    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyClass())).thenReturn(null);
    when(backendApiClient.getCached(eq(CachedCatalog.FREQUENCY_TYPES_ACTIVE), anyTypeRef()))
        .thenReturn(freqTypesPage);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/unit-ship-options"), anyTypeRef(), eq(missionId)))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(
            get("/missions/" + missionId)
                .param("fragment", "overview")
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.oidcLogin()
                        .idToken(token ->
                            token
                                .subject(UUID.randomUUID().toString())
                                .claim("preferred_username", "viewer1"))))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Befehl")))
        .andExpect(content().string(containsString("121,50")))
        .andExpect(content().string(not(containsString("Notfall"))))
        .andExpect(content().string(containsString("Alpha")))
        .andExpect(content().string(containsString("243,75")))
        .andExpect(content().string(not(containsString("Bravo"))));
  }

  /**
   * Verifies that the "Funk" panel is hidden when the frequency-types lookup fails, even though the
   * mission stores a central frequency value.
   */
  @Test
  void missionOverviewFragment_FreqTypesFetchFailed_CollapsesFunkPanel() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID befehlTypeId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionFrequencyDto befehlFrequency =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionFrequencyDto(
            UUID.randomUUID(),
            new de.greluc.krt.profit.basetool.frontend.mission.model.MissionFrequencyDto
                .FrequencyTypeRef(befehlTypeId, "Befehl"),
            null,
            new java.math.BigDecimal("121.50"),
            1L);

    MissionDto mission =
        new MissionDto(
            missionId,
            "Freq Mission",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            Collections.emptySet(),
            Collections.emptyList(),
            List.of(befehlFrequency),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            0,
            0,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);

    de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<Object> emptyPage =
        new de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<>(
            Collections.emptyList(), 0, 0, 0, 0, Collections.emptyList());
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyClass())).thenReturn(null);
    when(backendApiClient.getCached(eq(CachedCatalog.FREQUENCY_TYPES_ACTIVE), anyTypeRef()))
        .thenThrow(new RuntimeException("frequency types unavailable"));
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/unit-ship-options"), anyTypeRef(), eq(missionId)))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(
            get("/missions/" + missionId)
                .param("fragment", "overview")
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.oidcLogin()
                        .idToken(token ->
                            token
                                .subject(UUID.randomUUID().toString())
                                .claim("preferred_username", "viewer1"))))
        .andExpect(status().isOk())
        .andExpect(content().string(not(containsString(">Funk<"))))
        .andExpect(content().string(not(containsString("121,50"))));
  }

  /**
   * Verifies that the mission detail page renders without a template error when the mission has a
   * finance entry, including its edit button's rounded amount.
   *
   * <p>{@code ROLE_OFFICER} is granted via {@code oidcLogin()}, as finance data is only fetched for
   * OIDC members.
   */
  @Test
  void missionDetail_WithFinanceEntry_ShouldRenderEditButtonWithoutTemplateError()
      throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID entryId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionFinanceEntryDto entry =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionFinanceEntryDto(
            entryId,
            missionId,
            null,
            "Salvage income",
            de.greluc.krt.profit.basetool.frontend.mission.model.FinanceType.INCOME,
            new java.math.BigDecimal("1234.5"),
            1L);
    de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<
            de.greluc.krt.profit.basetool.frontend.mission.model.MissionFinanceEntryDto>
        financesPage =
            new de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<>(
                List.of(entry), 0, 1, 1, 1, Collections.emptyList());

    MissionDto mission =
        new MissionDto(
            missionId,
            "Finance Mission",
            null,
            null,
            "RUNNING",
            null,
            null,
            null,
            null,
            null,
            false,
            Collections.emptySet(),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            0,
            0,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);

    de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<Object> emptyPage =
        new de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<>(
            Collections.emptyList(), 0, 0, 0, 0, Collections.emptyList());
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenReturn(emptyPage);
    when(backendApiClient.get(anyString(), anyClass())).thenReturn(null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/finance-entries/summary"),
            eq(MissionFinanceTotalsDto.class),
            eq(missionId)))
        .thenReturn(
            new MissionFinanceTotalsDto(BigDecimal.ZERO, BigDecimal.ZERO, 0L, BigDecimal.ZERO, 0L));
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/finance-entries?size={size}"),
            anyTypeRef(),
            eq(missionId),
            eq(200)))
        .thenReturn(financesPage);
    when(backendApiClient.get(
            eq("/api/v1/refinery-orders?missionId={id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(Collections.emptyList());
    when(backendApiClient.get(
            eq("/api/v1/inventory/allocations?missionId={id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(
            get("/missions/" + missionId)
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.oidcLogin()
                        .authorities(
                            new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                "ROLE_MISSION_MANAGER"))
                        .idToken(token ->
                            token
                                .subject(UUID.randomUUID().toString())
                                .claim("preferred_username", "officer1"))))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail"))
        .andExpect(content().string(containsString("data-amount=\"1235\"")));
  }

  /**
   * Verifies the crew-board markup for a unit with one crew member holding one function: the job
   * chip-select, the multi-edit entry and the drop-zone wiring.
   */
  @Test
  @org.springframework.security.test.context.support.WithMockUser(roles = "KRT_MEMBER")
  void missionDetail_UnitWithCrew_RendersBoardRowWithChipSelect() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    UUID crewId = UUID.randomUUID();
    UUID jobTypeId = UUID.randomUUID();

    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto participant =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            participantId,
            null,
            "Crewman",
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);

    de.greluc.krt.profit.basetool.frontend.catalogue.model.JobTypeDto gunner =
        new de.greluc.krt.profit.basetool.frontend.catalogue.model.JobTypeDto(
            jobTypeId, "Gunner", null, "CREW", null, true, false, false, 1L);
    de.greluc.krt.profit.basetool.frontend.mission.model.MissionCrewDto crew =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionCrewDto(
            crewId, participantId, "Crewman", null, java.util.Set.of(gunner));
    de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto unit =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionUnitDto(
            unitId, "Alpha", null, null, null, true, null, null, null, List.of(crew));

    MissionDto mission =
        new MissionDto(
            missionId,
            "Board Mission",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            java.util.Set.of(participant),
            List.of(unit),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            0,
            1,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);

    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<JobTypeDto> crewJobTypesPage =
        new de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<>(
            List.of(
                new JobTypeDto(jobTypeId, "Gunner", null, "CREW", null, true, false, false, 0L)),
            0,
            1,
            1,
            1,
            Collections.emptyList());
    when(backendApiClient.getCached(eq(CachedCatalog.JOB_TYPES_CREW), anyTypeRef()))
        .thenReturn(crewJobTypesPage);

    mockMvc
        .perform(get("/missions/" + missionId))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail"))
        .andExpect(content().string(containsString("data-unit-id=\"" + unitId + "\"")))
        .andExpect(
            content().string(containsString("data-participant-id=\"" + participantId + "\"")))
        .andExpect(content().string(containsString("data-crew-id=\"" + crewId + "\"")))
        .andExpect(content().string(containsString("crew-role-select")))
        .andExpect(content().string(containsString("value=\"" + jobTypeId + "\" selected")))
        .andExpect(content().string(containsString("value=\"__edit\"")))
        .andExpect(content().string(containsString("chip--warning")));
  }

  /**
   * A unit holding a concept type shows the concept chip in place of „Nicht im Spiel", a unit of a
   * type only the game files dropped keeps „Nicht im Spiel", and both unit dialogs say that the
   * type list offers no concept ship (REQ-P4K-080).
   *
   * @throws Exception if the MockMvc exchange fails
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_UnitOfAConceptType_ShowsTheConceptChipAndTheDialogsSayConceptShipsAreOut()
      throws Exception {
    UUID missionId = UUID.randomUUID();
    MissionUnitDto concept =
        unitOfType(
            "Concept unit",
            shipTypeOf(
                "Javelin",
                true,
                de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus
                    .CONCEPT_SHIP));
    MissionUnitDto dropped =
        unitOfType(
            "Dropped unit",
            shipTypeOf(
                "Aurora CL",
                true,
                de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus.NOT_IN_GAME));
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(
            missionWithUnitsAndParticipants(
                missionId, java.util.Set.of(), List.of(concept, dropped)));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);

    String html =
        mockMvc
            .perform(get("/missions/" + missionId))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    String conceptCard = html.substring(html.indexOf("Concept unit"), html.indexOf("Dropped unit"));
    assertThat(conceptCard)
        .contains("data-testid=\"type-status-concept-ship\"", "Konzeptschiff")
        .doesNotContain("Nicht im Spiel");
    assertThat(html.substring(html.indexOf("Dropped unit")))
        .contains("data-testid=\"type-status-not-in-game\"");
    assertThat(html.split("data-testid=\"mission-unit-type-concept-hint\"", -1))
        .as("the add and the edit dialog carry the hint")
        .hasSize(3);
  }

  /**
   * A unit flying a loaner shows the chip „Loaner" after its type and keeps its owner as the
   * responsible member, a unit with a type and no ship shows the muted chip „nur Typ", and the ship
   * pickers offer a loaner with the suffix „· Loaner" (REQ-MISSION-006).
   *
   * @throws Exception if the MockMvc exchange fails
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_LoanerUnitShowsTheLoanerChip_TypeOnlyUnitShowsNurTyp_PickerMarksTheLoaner()
      throws Exception {
    UUID missionId = UUID.randomUUID();
    de.greluc.krt.profit.basetool.frontend.identity.model.UserDto kestrel =
        new de.greluc.krt.profit.basetool.frontend.identity.model.UserDto(
            UUID.randomUUID(),
            "kestrel",
            "Kestrel",
            "Kestrel",
            null,
            1,
            null,
            java.util.Set.of("KRT_MEMBER"),
            java.util.Set.of(),
            null,
            false,
            false,
            true,
            null,
            java.util.List.of(),
            1L,
            null,
            false);
    de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto participant =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto(
            UUID.randomUUID(),
            kestrel,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference.PAYOUT,
            1L);
    de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto polaris =
        shipTypeOf(
            "Polaris",
            false,
            de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus.FLIGHT_READY);
    MissionShipDto loaner =
        new MissionShipDto(UUID.randomUUID(), polaris, referenceTo(kestrel), true);
    MissionUnitDto carrier =
        new MissionUnitDto(
            UUID.randomUUID(), "Carrier", polaris, loaner, null, false, null, null, 0L, List.of());
    MissionUnitDto escort =
        unitOfType(
            "Escort",
            shipTypeOf(
                "Arrow",
                false,
                de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus
                    .FLIGHT_READY));
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(
            missionWithUnitsAndParticipants(
                missionId, java.util.Set.of(participant), List.of(carrier, escort)));
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/unit-ship-options"), anyTypeRef(), eq(missionId)))
        .thenReturn(List.of(loaner));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);

    String html =
        mockMvc
            .perform(get("/missions/" + missionId))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

    String board = html.substring(html.indexOf("board-units"));
    String carrierCard = board.substring(board.indexOf("Carrier"), board.indexOf("Escort"));
    assertThat(carrierCard)
        .contains("data-testid=\"mission-unit-loaner\"", ">Loaner<", "Kestrel")
        .doesNotContain("data-testid=\"mission-unit-type-only\"");
    assertThat(board.substring(board.indexOf("Escort")))
        .contains("data-testid=\"mission-unit-type-only\"", ">nur Typ<")
        .doesNotContain("data-testid=\"mission-unit-loaner\"");
    assertThat(html.split("Polaris \\(Kestrel\\) · Loaner", -1))
        .as("the add and the edit dialog offer the loaner with its suffix")
        .hasSize(3);
  }

  /**
   * Builds the reference a mission carries of a ship's owner.
   *
   * @param user the owner
   * @return the owner's reference
   */
  private static UserReferenceDto referenceTo(
      de.greluc.krt.profit.basetool.frontend.identity.model.UserDto user) {
    return new UserReferenceDto(
        user.id(), user.username(), user.displayName(), user.effectiveName(), user.rank());
  }

  /**
   * Builds a unit of a ship type without a ship or crew.
   *
   * @param name the unit's name
   * @param shipType the unit's type
   * @return the unit
   */
  private static MissionUnitDto unitOfType(
      String name, de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto shipType) {
    return new MissionUnitDto(
        UUID.randomUUID(), name, shipType, null, null, false, null, null, 0L, List.of());
  }

  /**
   * Builds a ship type with a status.
   *
   * @param name its name
   * @param notInGame whether the game files do not list it
   * @param status its status
   * @return the ship type
   */
  private static de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto shipTypeOf(
      String name,
      boolean notInGame,
      de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus status) {
    return new de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto(
        UUID.randomUUID(),
        name,
        null,
        null,
        null,
        false,
        null,
        false,
        null,
        false,
        notInGame,
        status,
        de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideDto.AUTOMATIC);
  }

  /**
   * The mission description is Markdown: the Uebersicht briefing panel must render it to HTML via
   * the {@code @markdown} bean (bold -> strong) while raw HTML in the source stays escaped — the
   * th:utext sink must never emit user-controlled markup.
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_DescriptionMarkdown_RendersHtmlAndEscapesRawTags() throws Exception {
    UUID missionId = UUID.randomUUID();

    MissionDto mission =
        new MissionDto(
            missionId,
            "Markdown Mission",
            "**Sammeln** bei ARC-L1 <script>alert('xss')</script>",
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            false,
            Collections.emptySet(),
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null,
            Collections.emptySet(),
            true,
            true,
            1L,
            1L,
            1L,
            1L,
            0,
            0,
            null,
            null,
            null,
            null,
            0L,
            java.util.List.of(),
            0L,
            java.util.List.of(),
            0L,
            null,
            null);

    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("<strong>Sammeln</strong>")))
        .andExpect(content().string(not(containsString("<script>alert"))));
  }

  /** Minimal editable mission (canEdit + canManageManagers) for the fragment-render assertions. */
  private static MissionDto editableMission(UUID id) {
    return editableMission(id, Collections.emptyList());
  }

  private static MissionDto editableMission(
      UUID id,
      List<de.greluc.krt.profit.basetool.frontend.mission.model.MissionFrequencyDto> frequencies) {
    return new MissionDto(
        id,
        "Frag Mission",
        null,
        null,
        "PLANNED",
        null,
        null,
        null,
        null,
        null,
        false,
        Collections.emptySet(),
        Collections.emptyList(),
        frequencies,
        null,
        null,
        Collections.emptySet(),
        true,
        true,
        1L,
        1L,
        1L,
        1L,
        0,
        0,
        null,
        null,
        null,
        null,
        0L,
        java.util.List.of(),
        0L,
        java.util.List.of(),
        0L,
        null,
        null);
  }

  /**
   * Verifies that the Verwaltung "Organisation" panel offers a delete control for a typed frequency
   * that carries a value, pointing at that frequency row, and none for a type without a value.
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_OrganisationFragment_OffersDeleteForTypedFrequencyWithValue()
      throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID leadTypeId = UUID.randomUUID();
    UUID hubTypeId = UUID.randomUUID();
    UUID leadFrequencyId = UUID.randomUUID();
    de.greluc.krt.profit.basetool.frontend.mission.model.MissionFrequencyDto leadFrequency =
        new de.greluc.krt.profit.basetool.frontend.mission.model.MissionFrequencyDto(
            leadFrequencyId,
            new de.greluc.krt.profit.basetool.frontend.mission.model.MissionFrequencyDto
                .FrequencyTypeRef(leadTypeId, "Einsatzleitung"),
            null,
            new java.math.BigDecimal("304.00"),
            1L);
    de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<FrequencyTypeDto>
        freqTypesPage =
            new de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse<>(
                List.of(
                    new FrequencyTypeDto(leadTypeId, "Einsatzleitung", null, true, 0, 0L),
                    new FrequencyTypeDto(hubTypeId, "Umschlagplatz", null, true, 1, 0L)),
                0,
                2,
                2,
                1,
                Collections.emptyList());
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId, List.of(leadFrequency)));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    when(backendApiClient.getCached(eq(CachedCatalog.FREQUENCY_TYPES_ACTIVE), anyTypeRef()))
        .thenReturn(freqTypesPage);

    String body =
        mockMvc
            .perform(get("/missions/" + missionId).param("fragment", "organisation"))
            .andExpect(status().isOk())
            .andExpect(view().name("mission/mission-detail :: organisationPanel"))
            .andExpect(content().string(containsString("data-trigger=\"typed-freq-delete\"")))
            .andExpect(content().string(containsString("data-freq-id=\"" + leadFrequencyId + "\"")))
            .andReturn()
            .getResponse()
            .getContentAsString();
    org.assertj.core.api.Assertions.assertThat(body.split("data-trigger=\"typed-freq-delete\"", -1))
        .hasSize(2);
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_CrewBoardFragment_RendersBoardOnly() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "crew-board"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: crewBoard"))
        .andExpect(content().string(containsString("id=\"board-pool\"")))
        .andExpect(content().string(not(containsString("mission-head-sticky"))))
        .andExpect(content().string(not(containsString("id=\"pane-fin\""))));
  }

  /**
   * Verifies that the tab and the place on a unit follow the backend's answer who belongs to the
   * mission's circle, on the page and in a fresh crew board alike (REQ-MISSION-039).
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER"})
  void missionDetail_showsTheLoadoutsToTheCircleOnly() throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    MissionShipDto ship = new MissionShipDto(UUID.randomUUID(), null, null, false);
    MissionUnitDto unit =
        new MissionUnitDto(unitId, "Alpha", null, ship, null, false, null, null, 0L, List.of());
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(missionWithUnitsAndParticipants(missionId, java.util.Set.of(), List.of(unit)));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    when(backendApiClient.get(
            "/api/v1/loadouts/missions/{missionId}/access", Void.class, missionId))
        .thenReturn(null, (Void) null)
        .thenThrow(new BackendServiceException("refused", null, 404));
    String place = "data-loadout-place=\"" + unitId + "\"";
    String tab = "data-tab=\"loadouts\"\\s+hidden=\"hidden\"";

    assertThat(detail(missionId, null))
        .contains(place, "data-readable=\"true\"")
        .doesNotContainPattern(tab);
    assertThat(detail(missionId, "crew-board")).contains(place, "data-loadouts-readable=\"true\"");
    assertThat(detail(missionId, null))
        .containsPattern(tab)
        .contains("data-readable=\"false\"")
        .doesNotContain(place);
    for (String section : List.of("crew-board", "overview")) {
      assertThat(detail(missionId, section))
          .contains("data-loadouts-readable=\"false\"")
          .doesNotContain(place);
    }
  }

  private String detail(UUID missionId, String fragment) throws Exception {
    var request = get("/missions/" + missionId);
    return mockMvc
        .perform(fragment == null ? request : request.param("fragment", fragment))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_FinanceFragment_RendersFinancePaneOnly() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "finance"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: financeSection"))
        .andExpect(content().string(containsString("id=\"finance-count-meta\"")))
        .andExpect(content().string(not(containsString("mission-head-sticky"))))
        .andExpect(content().string(not(containsString("id=\"pane-crew\""))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_MgmtFragment_RendersManagementPanelOnly() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "mgmt"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: mgmtPanels"))
        .andExpect(content().string(containsString("new-manager-id")))
        .andExpect(content().string(not(containsString("mission-head-sticky"))))
        .andExpect(content().string(not(containsString("id=\"board-pool\""))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_StepsEditorFragment_RendersStepsEditorOnly() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "steps-editor"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: stepsEditor"))
        .andExpect(content().string(containsString("id=\"mission-step-list\"")))
        .andExpect(content().string(not(containsString("mission-head-sticky"))))
        .andExpect(content().string(not(containsString("id=\"pane-fin\""))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_ObjectivesEditorFragment_RendersObjectivesEditorOnly() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "objectives-editor"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: objectivesEditor"))
        .andExpect(content().string(containsString("id=\"mission-objective-list\"")))
        .andExpect(content().string(not(containsString("mission-head-sticky"))))
        .andExpect(content().string(not(containsString("id=\"pane-fin\""))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_FrequenciesEditorFragment_RendersFrequenciesEditorOnly() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "frequencies-editor"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: frequenciesEditor"))
        .andExpect(content().string(containsString("id=\"mission-custom-freq-list\"")))
        .andExpect(content().string(not(containsString("mission-head-sticky"))))
        .andExpect(content().string(not(containsString("id=\"pane-fin\""))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_OrganisationFragment_RendersPartyLeadAndTypedFrequenciesOnly()
      throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "organisation"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: organisationPanel"))
        .andExpect(content().string(containsString("id=\"party-lead-display\"")))
        .andExpect(content().string(not(containsString("mission-head-sticky"))))
        .andExpect(content().string(not(containsString("id=\"mission-custom-freq-list\""))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_OrganisationFragment_ErrorPathRendersSectionSizedAlert() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenThrow(new RuntimeException("boom"));

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "organisation"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: fragmentError"))
        .andExpect(content().string(not(containsString("mission-head-sticky"))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_FragmentBackendError_RendersInlineErrorFragmentNotRedirect() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenThrow(new RuntimeException("backend unavailable"));

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "crew-board"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: fragmentError"))
        .andExpect(content().string(containsString("role=\"alert\"")))
        .andExpect(content().string(not(containsString("mission-head-sticky"))))
        .andExpect(content().string(not(containsString("id=\"board-pool\""))));
  }

  /**
   * Asserts that the member-only finance reads (summary, entries page, refinery) were not issued.
   */
  private void verifyNoFinanceReads(UUID missionId) {
    verify(backendApiClient, never())
        .get(eq("/api/v1/missions/{id}/finance-entries/summary"), anyClass(), eq(missionId));
    verify(backendApiClient, never())
        .get(
            eq("/api/v1/missions/{id}/finance-entries?size={size}"),
            anyTypeRef(),
            eq(missionId),
            eq(200));
    verify(backendApiClient, never())
        .get(eq("/api/v1/refinery-orders?missionId={id}"), anyTypeRef(), eq(missionId));
    verify(backendApiClient, never())
        .get(eq("/api/v1/inventory/allocations?missionId={id}"), anyTypeRef(), eq(missionId));
  }

  /**
   * Asserts that the all-users roster read ({@code /users/lookup}) was not issued; the owner and
   * manager pickers search {@code /users/search} on demand.
   */
  private void verifyNoUserLookupRead() {
    verify(backendApiClient, never()).get(eq("/api/v1/users/lookup"), anyTypeRef());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_CrewBoardFragment_SkipsFinanceAndMgmtReads() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "crew-board"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: crewBoard"));

    verifyNoFinanceReads(missionId);
    verifyNoUserLookupRead();
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_OverviewFragment_SkipsFinanceMgmtAndShipReads() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "overview"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: overviewSection"));

    verifyNoFinanceReads(missionId);
    verifyNoUserLookupRead();
    verify(backendApiClient, never())
        .get(eq("/api/v1/missions/{id}/unit-ship-options"), anyTypeRef(), eq(missionId));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_FinanceFragment_IssuesFinanceReads() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "finance"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: financeSection"));

    verify(backendApiClient)
        .get(
            eq("/api/v1/missions/{id}/finance-entries/summary"),
            eq(MissionFinanceTotalsDto.class),
            eq(missionId));
    verify(backendApiClient)
        .get(
            eq("/api/v1/missions/{id}/finance-entries?size={size}"),
            anyTypeRef(),
            eq(missionId),
            eq(200));
    verify(backendApiClient)
        .get(eq("/api/v1/refinery-orders?missionId={id}"), anyTypeRef(), eq(missionId));
    verify(backendApiClient)
        .get(eq("/api/v1/inventory/allocations?missionId={id}"), anyTypeRef(), eq(missionId));
  }

  /** Verifies that only the stolen row of the mission's stock table carries the stolen chip. */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_FinanceFragment_MarksOnlyTheStolenInventoryRow() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);
    when(backendApiClient.get(
            eq("/api/v1/inventory/allocations?missionId={id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(List.of(missionStock("Titanium", false), missionStock("Quantanium", true)));

    String html =
        mockMvc
            .perform(
                get("/missions/" + missionId)
                    .param("fragment", "finance")
                    .header("Accept-Language", "de"))
            .andExpect(status().isOk())
            .andExpect(view().name("mission/mission-detail :: financeSection"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html.split("data-testid=\"stolen-chip\"", -1).length - 1)
        .as("exactly one stolen chip in the stock table")
        .isEqualTo(1);
    assertThat(enclosingRow(html, "Quantanium"))
        .as("the stolen row carries the chip")
        .contains("data-testid=\"stolen-chip\"")
        .contains(">Gestohlen<");
    assertThat(enclosingRow(html, "Titanium"))
        .as("the legitimate row carries no chip")
        .doesNotContain("data-testid=\"stolen-chip\"");
  }

  /** Verifies that a mission's stock table without stolen entries renders no stolen chip. */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_FinanceFragment_NoStolenInventory_RendersNoChip() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);
    when(backendApiClient.get(
            eq("/api/v1/inventory/allocations?missionId={id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(List.of(missionStock("Titanium", false)));

    mockMvc
        .perform(
            get("/missions/" + missionId)
                .param("fragment", "finance")
                .header("Accept-Language", "de"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: financeSection"))
        .andExpect(content().string(containsString("Titanium")))
        .andExpect(content().string(not(containsString("data-testid=\"stolen-chip\""))));
  }

  /**
   * Builds one SCU stock entry allocated to a mission, with owner and location set.
   *
   * @param materialName the material name, unique within the rendered fragment
   * @param stolen whether the entry is marked stolen
   * @return the inventory entry
   */
  private static InventoryItemDto missionStock(String materialName, boolean stolen) {
    return new InventoryItemDto(
        UUID.randomUUID(),
        new UserReferenceDto(UUID.randomUUID(), "owner", null, "Owner", null),
        new MaterialReferenceDto(UUID.randomUUID(), materialName, "SCU"),
        null,
        new LocationReferenceDto(UUID.randomUUID(), "Everus Harbor"),
        500,
        12.5,
        false,
        stolen,
        List.of(),
        null,
        List.of(),
        null,
        null,
        null,
        1L,
        true,
        Instant.now());
  }

  /**
   * Returns the table row of the rendered markup that encloses the first occurrence of the marker.
   *
   * @param html the rendered markup
   * @param marker text that occurs first inside the wanted row
   * @return the row's markup from its opening tag up to its closing tag
   */
  private static String enclosingRow(String html, String marker) {
    int at = html.indexOf(marker);
    assertThat(at).as("%s is rendered", marker).isNotNegative();
    int start = html.lastIndexOf("<tr", at);
    int end = html.indexOf("</tr>", at);
    assertThat(start).as("%s sits inside a <tr>", marker).isNotNegative();
    assertThat(end).as("%s sits inside a closed <tr>", marker).isGreaterThan(at);
    return html.substring(start, end);
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_MgmtFragment_SkipsFinanceAndUserLookupReads() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(get("/missions/" + missionId).param("fragment", "mgmt"))
        .andExpect(status().isOk())
        .andExpect(view().name("mission/mission-detail :: mgmtPanels"));

    verifyNoUserLookupRead();
    verifyNoFinanceReads(missionId);
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_FullPage_StillIssuesEveryGatedRead() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);

    mockMvc.perform(get("/missions/" + missionId)).andExpect(status().isOk());

    verify(backendApiClient)
        .get(
            eq("/api/v1/missions/{id}/finance-entries/summary"),
            eq(MissionFinanceTotalsDto.class),
            eq(missionId));
    verifyNoUserLookupRead();
    verify(backendApiClient)
        .get(eq("/api/v1/missions/{id}/unit-ship-options"), anyTypeRef(), eq(missionId));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void setPartyLeadAjax_Success_ReturnsRefreshedMission() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.put(
            eq("/api/v1/missions/{id}/party-lead"), any(), eq(Void.class), eq(missionId)))
        .thenReturn(null);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));

    String body = "{\"guestName\":\"Lead Guy\",\"version\":0}";
    mockMvc
        .perform(
            put("/missions/" + missionId + "/party-lead/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void setPartyLeadAjax_BackendConflict_Returns409() throws Exception {
    UUID missionId = UUID.randomUUID();
    when(backendApiClient.put(
            eq("/api/v1/missions/{id}/party-lead"), any(), eq(Void.class), eq(missionId)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
                "Conflict", null, 409));

    String body = "{\"guestName\":\"Ambiguous\",\"version\":0}";
    mockMvc
        .perform(
            put("/missions/" + missionId + "/party-lead/ajax")
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isConflict());
  }

  /**
   * Builds a participant row carrying only an id, an optional guest name and a version.
   *
   * @param id the participant id
   * @param guestName the guest name, or {@code null}
   * @param version the row version
   * @return the participant row
   */
  private static MissionParticipantDto participant(UUID id, String guestName, Long version) {
    return new MissionParticipantDto(
        id, null, guestName, null, null, null, null, null, null, null, version);
  }

  /** The stock of a mission links the place it lies at on the starmap. */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void missionDetail_FinanceFragment_LinksThePlaceOfItsStockOnTheStarmap() throws Exception {
    UUID missionId = UUID.randomUUID();
    InventoryItemDto stock = missionStock("Titanium", false);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(editableMission(missionId));
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    stubEmptyFinance(missionId);
    when(backendApiClient.get(
            eq("/api/v1/inventory/allocations?missionId={id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(List.of(stock));
    var finance = get("/missions/" + missionId).param("fragment", "finance");

    mockMvc
        .perform(finance)
        .andExpect(content().string(containsString("Everus Harbor")))
        .andExpect(content().string(not(containsString(StarmapPlaces.SYMBOL))));

    StarmapPlaces.show(backendApiClient, stock.location().id());

    mockMvc
        .perform(finance)
        .andExpect(
            content().string(containsString(StarmapPlaces.link(stock.location().id(), "stock"))));
  }
}
