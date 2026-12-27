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
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightChanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightStarting;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Nothing that is stored keeps the drive a ship brings once another one is chosen (REQ-TRADE-104).
 */
@SpringBootTest
class ChosenDriveKeepingTest {

  @Autowired private ApplicationContext context;
  @Autowired private MissionFlights flights;
  @Autowired private MissionRouteService routes;
  @Autowired private FlightChanges changes;
  @Autowired private FlightStarting starting;
  @Autowired private JdbcTemplate jdbc;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private MissionFlightWorld world;
  private UUID own;
  private UUID chosen;

  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    FittedDrives drives = new FittedDrives(context, committed);
    own = drives.drive("Own drive " + UUID.randomUUID(), TestDrives.TS_2);
    chosen = drives.drive("Chosen drive " + UUID.randomUUID(), TestDrives.BEACON);
    world.flyPilotsShip(drives, own);
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void takingOverTheShipsAndWritingBackKeepsOnlyTheChosenDrive() {
    world.storePlan(chosen);
    MemberFlight started =
        as(
            world.pilot,
            () -> flights.start(world.pilot, world.missionId, world.routeId, UUID.randomUUID()));

    MemberFlight taken =
        as(
            world.pilot,
            () ->
                changes.takeShips(
                    FlightWriter.of(world.pilot), started.id(), started.routeCounter()));
    keepsOnlyTheChosenDrive("trade_route_flight", taken.id());

    as(
        world.manager,
        () -> {
          routes.replaceContent(
              world.manager,
              world.missionId,
              world.routeId,
              new MissionRouteContentRequest(
                  new RouteBase(null, null, taken.id(), taken.routeCounter()), 1L, null, null));
          return true;
        });
    keepsOnlyTheChosenDrive("trade_route_mission", world.routeId);
  }

  @Test
  void aFlightOfOnesOwnKeepsOnlyTheChosenDrive() {
    UUID plan = world.plan(chosen);

    MemberFlight flight =
        as(
            world.manager,
            () ->
                starting.start(
                    FlightWriter.of(world.manager),
                    new FlightStartRequest(
                        UUID.randomUUID(),
                        plan,
                        0,
                        FlightSourceKind.COMPUTED,
                        null,
                        null,
                        null,
                        null)));

    keepsOnlyTheChosenDrive("trade_route_flight", flight.id());
  }

  private void keepsOnlyTheChosenDrive(@NotNull String table, @NotNull UUID id) {
    assertThat(
            jdbc.queryForObject(
                "SELECT request::text || ships::text FROM " + table + " WHERE id = ?",
                String.class,
                id))
        .contains(chosen.toString())
        .doesNotContain(own.toString());
  }
}
