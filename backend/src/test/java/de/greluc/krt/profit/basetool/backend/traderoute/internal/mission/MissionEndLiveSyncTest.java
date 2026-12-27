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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import static de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionFlightWorld.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.exchange.RouteToolSwitchRow;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** An open page of a mission hears that its routes froze or thawed (REQ-TRADE-144). */
@SpringBootTest
class MissionEndLiveSyncTest {

  @Autowired private ApplicationContext context;
  @Autowired private MissionService missions;
  @Autowired private MissionFlights flights;
  @Autowired private SystemSettings settings;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private LiveSyncPublisher publisher;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private RouteToolSwitchRow tool;
  private MissionFlightWorld world;

  @BeforeEach
  void setUp() {
    tool = new RouteToolSwitchRow(jdbc);
    world = new MissionFlightWorld(context, committed);
    settings.putSettingValue(RouteToolSwitchRow.KEY, "true");
    clearInvocations(publisher);
  }

  @AfterEach
  void switchOff() {
    tool.restore();
    world.close();
  }

  @ParameterizedTest
  @ValueSource(strings = {"COMPLETED", "CANCELLED"})
  void aMissionThatEndsWithoutAFlightTellsItsRoutes(@NotNull String status) {
    moveTo(status, 0L);

    assertThat(announced()).contains("routes");
  }

  @Test
  void aMissionThatOpensAgainTellsItsRoutes() {
    moveTo("COMPLETED", 0L);
    clearInvocations(publisher);

    moveTo("PLANNED", 1L);

    assertThat(announced()).contains("routes");
  }

  @Test
  void aMissionThatEndsWithAFlightTellsItsRoutes() {
    as(
        world.pilot,
        () -> flights.start(world.pilot, world.missionId, world.routeId, UUID.randomUUID()));
    clearInvocations(publisher);

    moveTo("COMPLETED", 0L);

    assertThat(announced()).contains("routes");
  }

  private void moveTo(@NotNull String status, long coreVersion) {
    as(
        world.manager,
        () ->
            missions.updateCoreSection(
                world.missionId, "Flight", null, null, status, null, null, coreVersion));
  }

  @NotNull
  private List<String> announced() {
    ArgumentCaptor<List<String>> sections = ArgumentCaptor.captor();
    verify(publisher, atLeast(0))
        .publishAfterCommit(
            eq(LiveSyncTopic.of(LiveSyncTopicClass.MISSION, world.missionId)), sections.capture());
    return sections.getAllValues().stream().flatMap(List::stream).toList();
  }
}
