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

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ParallelPageLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PayoutPreference;
import de.greluc.krt.profit.basetool.frontend.kernel.security.FrontendAuthHelperService;
import de.greluc.krt.profit.basetool.frontend.loadout.client.MissionLoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.mission.client.MissionBackendClient;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionParticipantDto;
import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;

class ParticipationCalculationTest {

  private static final ParallelPageLoader PARALLEL = new ParallelPageLoader();

  @Test
  void testParticipationCalculation_KeyType() {
    UUID missionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();

    Instant missionStart = Instant.parse("2024-04-04T10:00:00Z");
    Instant missionEnd = Instant.parse("2024-04-04T12:00:00Z");

    MissionParticipantDto participant =
        new MissionParticipantDto(
            participantId,
            null,
            "P1",
            null,
            null,
            null,
            null,
            missionStart,
            missionEnd,
            PayoutPreference.PAYOUT,
            1L);

    MissionDto mission =
        new MissionDto(
            missionId,
            "Test Mission",
            null,
            null,
            "FINISHED",
            null,
            null,
            missionStart,
            null,
            missionEnd,
            false,
            Set.of(participant),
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

    BackendApiClient backendApiClient = mock(BackendApiClient.class);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);

    MissionPageController controller =
        new MissionPageController(
            new MissionBackendClient(backendApiClient),
            mock(FrontendAuthHelperService.class),
            PARALLEL,
            mock(MissionLoadoutBackendClient.class));
    Model model = new ConcurrentModel();

    controller.missionDetail(missionId, model, null, null);

    Map<?, ?> percentages = (Map<?, ?>) model.getAttribute("participationPercentages");
    assertNotNull(percentages);

    assertNotNull(percentages.get(participantId), "Map should contain UUID keys");
  }

  @Test
  void testParticipationCalculation_Algorithm() {}

  @Test
  void testParticipationCalculation_MissingStartTime() {
    UUID missionId = UUID.randomUUID();
    UUID p1Id = UUID.randomUUID();
    UUID p2Id = UUID.randomUUID();

    Instant missionStart = Instant.parse("2024-04-04T10:00:00Z");
    Instant missionEnd = Instant.parse("2024-04-04T12:00:00Z");

    MissionParticipantDto p1 =
        new MissionParticipantDto(
            p1Id,
            null,
            "P1",
            null,
            null,
            null,
            null,
            missionStart,
            missionStart.plusSeconds(3600),
            PayoutPreference.PAYOUT,
            1L);

    MissionParticipantDto p2 =
        new MissionParticipantDto(
            p2Id, null, "P2", null, null, null, null, null, null, PayoutPreference.PAYOUT, 1L);

    MissionDto mission =
        new MissionDto(
            missionId,
            "Test Mission",
            null,
            null,
            "FINISHED",
            null,
            null,
            missionStart,
            null,
            missionEnd,
            false,
            Set.of(p1, p2),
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
            2,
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

    BackendApiClient backendApiClient = mock(BackendApiClient.class);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(missionId)))
        .thenReturn(mission);

    MissionPageController controller =
        new MissionPageController(
            new MissionBackendClient(backendApiClient),
            mock(FrontendAuthHelperService.class),
            PARALLEL,
            mock(MissionLoadoutBackendClient.class));
    Model model = new ConcurrentModel();

    controller.missionDetail(missionId, model, null, null);

    Map<?, ?> percentages = (Map<?, ?>) model.getAttribute("participationPercentages");
    assertNotNull(percentages);

    assertTrue(
        percentages.containsKey(p2Id), "P2 should have a percentage entry even without startTime");
    assertEquals(
        0.0, ((Number) percentages.get(p2Id)).doubleValue(), 0.001, "P2 percentage should be 0.0");
    assertEquals(
        100.0,
        ((Number) percentages.get(p1Id)).doubleValue(),
        0.001,
        "P1 percentage should be 100.0");
  }
}
