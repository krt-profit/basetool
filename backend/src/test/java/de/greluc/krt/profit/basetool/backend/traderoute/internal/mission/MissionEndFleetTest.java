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

import de.greluc.krt.profit.basetool.backend.mission.internal.MissionService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

/**
 * A route planned with a hangar ship whose loadout brings its drive, before and after the end of
 * its mission: a frozen route never says that its fleet changed (REQ-TRADE-197).
 */
@SpringBootTest
class MissionEndFleetTest {

  @Autowired private ApplicationContext context;
  @Autowired private MissionService missions;
  @Autowired private MissionRouteViews views;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private MissionFlightWorld world;
  private UUID fitted;

  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    FittedDrives drives = new FittedDrives(context, committed);
    fitted = drives.drive("Fitted drive " + UUID.randomUUID(), TestDrives.BEACON);
    world.flyPilotsShip(drives, fitted);
    world.storePlan(null);
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void theFleetOfAnOpenMissionIsAsPlanned() {
    assertThatTheFleetIsUnchanged();
    assertThat(driveShown()).isEqualTo(fitted);
  }

  @ParameterizedTest
  @ValueSource(strings = {"COMPLETED", "CANCELLED"})
  void theFleetOfAMissionThatIsOverStaysAsPlanned(@NotNull String status) {
    as(
        world.manager,
        () ->
            missions.updateCoreSection(
                world.missionId, "Flight", null, null, status, null, null, 0L));

    assertThatTheFleetIsUnchanged();
    assertThat(driveShown()).isNull();
  }

  private void assertThatTheFleetIsUnchanged() {
    assertThat(as(world.manager, () -> views.list(world.missionId)).routes())
        .singleElement()
        .satisfies(route -> {
          assertThat(route.fleetChanged()).isFalse();
          assertThat(route.ships())
              .singleElement()
              .satisfies(ship -> assertThat(ship.changes()).isEmpty());
        });
  }

  private UUID driveShown() {
    MissionRouteShip ship =
        as(world.manager, () -> views.list(world.missionId)).routes().getFirst().ships().getFirst();
    return ship.drive() == null ? null : ship.drive().itemId();
  }
}
