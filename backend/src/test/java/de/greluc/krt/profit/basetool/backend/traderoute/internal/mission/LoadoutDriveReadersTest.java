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

import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import java.util.UUID;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * What an outsider, a crew member, the ship's owner and the mission's lead read of the drives of a
 * mission route (REQ-TRADE-104).
 */
@SpringBootTest
class LoadoutDriveReadersTest {

  @Autowired private ApplicationContext context;
  @Autowired private MissionFlights flights;
  @Autowired private MissionRouteViews views;
  @Autowired private JsonMapper json;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final String ownName = "Own drive " + UUID.randomUUID();
  private MissionFlightWorld world;
  private JobOwner outsider;
  private JobOwner crewMember;
  private JobOwner owner;
  private JobOwner lead;
  private UUID own;
  private UUID chosen;

  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    outsider = world.reader;
    crewMember = world.crewMate(committed);
    owner = world.pilot;
    lead = world.manager;
    FittedDrives drives = new FittedDrives(context, committed);
    own = drives.drive(ownName, TestDrives.TS_2);
    chosen = drives.drive("Chosen drive " + UUID.randomUUID(), TestDrives.BEACON);
    world.flyPilotsShip(drives, own);
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void theShipsOwnDriveIsForTheCircle() {
    fly(null);

    for (JobOwner member : new JobOwner[] {crewMember, owner, lead}) {
      assertThat(list(member)).contains(own.toString());
      assertThat(opened(member)).contains(own.toString());
      assertThat(flight(member)).contains(own.toString());
    }
    assertThat(list(outsider) + opened(outsider) + flight(outsider))
        .doesNotContain(own.toString(), ownName);
  }

  @Test
  void aChosenDriveIsForEveryoneAndHidesTheOwnOneInPlanAndFlight() {
    fly(chosen);

    for (JobOwner member : new JobOwner[] {outsider, crewMember, owner, lead}) {
      assertThat(opened(member)).contains(chosen.toString());
      assertThat(flight(member))
          .contains(chosen.toString())
          .doesNotContain(own.toString(), ownName);
    }
    assertThat(list(outsider) + opened(outsider)).doesNotContain(own.toString(), ownName);
  }

  private void fly(UUID chosenDrive) {
    world.storePlan(chosenDrive);
    assertThat(
            as(owner, () -> flights.start(owner, world.missionId, world.routeId, UUID.randomUUID()))
                .mission())
        .isNotNull();
  }

  @NotNull
  private String list(@NotNull JobOwner member) {
    return told(member, () -> views.list(world.missionId));
  }

  @NotNull
  private String opened(@NotNull JobOwner member) {
    return told(member, () -> views.read(world.missionId, world.routeId));
  }

  @NotNull
  private String flight(@NotNull JobOwner member) {
    return told(member, () -> flights.show(world.missionId, world.routeId));
  }

  @NotNull
  private String told(@NotNull JobOwner member, @NotNull Supplier<Object> call) {
    return json.writeValueAsString(as(member, call));
  }
}
