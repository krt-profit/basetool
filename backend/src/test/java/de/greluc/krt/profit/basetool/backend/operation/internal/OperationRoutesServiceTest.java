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

package de.greluc.krt.profit.basetool.backend.operation.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionVisibility;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionRouteOverview;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionRouteOverviews;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Which missions an operation lists with their trade routes (REQ-TRADE-104). */
@ExtendWith(MockitoExtension.class)
class OperationRoutesServiceTest {

  private static final UUID OPERATION = UUID.randomUUID();
  private static final Instant NOON = Instant.parse("2954-06-15T12:00:00Z");

  @Mock private OperationRepository operations;
  @Mock private MissionVisibility visibility;
  @Mock private MissionRouteOverviews routes;
  @InjectMocks private OperationRoutesService service;

  @Test
  void theMissionsWithRoutesAreListedByTheirStart() {
    Mission late = mission("Late", NOON.plusSeconds(3600));
    Mission early = mission("Early", NOON);
    Mission bare = mission("Bare", NOON);
    linked(late, early, bare);
    when(visibility.canSeeMission(late)).thenReturn(true);
    when(visibility.canSeeMission(early)).thenReturn(true);
    when(visibility.canSeeMission(bare)).thenReturn(true);
    when(routes.ofMissions(anyCollection()))
        .thenReturn(Map.of(late.getId(), List.of(route("B")), early.getId(), List.of(route("A"))));

    assertThat(service.routesOf(OPERATION))
        .extracting(OperationMissionRoutesDto::missionName)
        .containsExactly("Early", "Late");
  }

  @Test
  void aMissionTheCallerMayNotSeeIsNeitherAskedForNorNamed() {
    Mission open = mission("Open", NOON);
    Mission hidden = mission("Hidden", NOON);
    linked(open, hidden);
    when(visibility.canSeeMission(open)).thenReturn(true);
    when(visibility.canSeeMission(hidden)).thenReturn(false);
    when(routes.ofMissions(List.of(open.getId())))
        .thenReturn(Map.of(open.getId(), List.of(route("A"))));

    assertThat(service.routesOf(OPERATION))
        .extracting(OperationMissionRoutesDto::missionName)
        .containsExactly("Open");
    verify(routes).ofMissions(List.of(open.getId()));
  }

  @Test
  void anUnknownOperationIsNotFound() {
    when(operations.findById(OPERATION)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.routesOf(OPERATION)).isInstanceOf(NotFoundException.class);
  }

  private void linked(Mission... missions) {
    Operation operation = new Operation();
    List.of(missions).forEach(operation::addMission);
    when(operations.findById(OPERATION)).thenReturn(Optional.of(operation));
  }

  private static Mission mission(String name, Instant start) {
    Mission mission = new Mission();
    mission.setId(UUID.randomUUID());
    mission.setName(name);
    mission.setPlannedStartTime(start);
    return mission;
  }

  private static MissionRouteOverview route(String name) {
    return new MissionRouteOverview(
        UUID.randomUUID(),
        name,
        "a - b",
        1,
        BigDecimal.TEN,
        60.0,
        BigDecimal.ONE,
        BigDecimal.TWO,
        BigDecimal.ZERO);
  }
}
