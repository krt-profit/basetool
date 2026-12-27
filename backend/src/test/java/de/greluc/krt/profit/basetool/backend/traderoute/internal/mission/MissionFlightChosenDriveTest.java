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
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightChanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightProgress;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.util.Set;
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
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * A fleet that flies another drive than its hangar ship's loadout brings: a member outside the
 * mission's circle sees the chosen one and never learns the other (REQ-TRADE-104, REQ-TRADE-137).
 */
@SpringBootTest
class MissionFlightChosenDriveTest {

  @Autowired private ApplicationContext context;
  @Autowired private MissionFlights flights;
  @Autowired private FlightChanges changes;
  @Autowired private FlightProgress progress;
  @Autowired private FlightEnding ending;
  @Autowired private SavedRouteService saved;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final String ownName = "Own drive " + UUID.randomUUID();
  private MissionFlightWorld world;
  private UUID own;
  private UUID chosen;
  private MemberFlight flight;

  /**
   * Plans, stores and starts the route with a chosen drive; the reader leads the unit. The flight
   * then holds the ship's own drive beside it.
   */
  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    FittedDrives drives = new FittedDrives(context, committed);
    own = drives.drive(ownName, TestDrives.TS_2);
    chosen = drives.drive("Chosen drive " + UUID.randomUUID(), TestDrives.BEACON);
    jdbc.update(
        "UPDATE mission_unit SET responsible_user_id = ? WHERE id = ?",
        world.reader.memberId(),
        world.unitId);
    world.flyPilotsShip(drives, own);
    world.storePlan(chosen);
    flight =
        as(
            world.pilot,
            () -> flights.start(world.pilot, world.missionId, world.routeId, UUID.randomUUID()));
    assertThat(
            jdbc.queryForObject(
                "SELECT request::text || ships::text FROM trade_route_flight WHERE id = ?",
                String.class,
                flight.id()))
        .contains(chosen.toString())
        .doesNotContain(own.toString());
    jdbc.update(
        "UPDATE trade_route_flight"
            + " SET request = jsonb_set(request, '{ships,0,values,drive}', ?::jsonb) WHERE id = ?",
        json.writeValueAsString(
            new RouteShipDrive(own, DriveSource.LOADOUT, false, Set.of(), TestDrives.TS_2, null)),
        flight.id());
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void theFlightNamesOnlyTheChosenDrive() {
    concealsTheOwnDrive(shownTo(world.reader));
    assertThat(shownTo(world.pilot)).contains(own.toString(), chosen.toString());
  }

  @Test
  void theAnswerOfAnEditNamesOnlyTheChosenDrive() {
    concealsTheOwnDrive(
        told(
            world.reader,
            () ->
                world.ended(
                    world.reader,
                    new RouteEdit(
                        current(),
                        null,
                        MissionFlightWorld.stops(world.market.a, world.market.b, world.market.c),
                        null,
                        null))));
  }

  @Test
  void aCopyFliesTheChosenDrive() {
    concealsTheOwnDrive(copied());
  }

  @Test
  void aCopyOfAFlightUnderwayFliesTheChosenDrive() {
    FlightLoadingJob job = flight.loadingJobs().getFirst();
    as(
        world.pilot,
        () ->
            progress.tick(
                FlightWriter.of(world.pilot),
                flight.id(),
                job.id(),
                new FlightTickRequest(true, null, null, job.version())));

    concealsTheOwnDrive(copied());
  }

  @Test
  void takingOverTheShipsNamesOnlyTheChosenDrive() {
    concealsTheOwnDrive(
        told(
            world.reader,
            () ->
                changes.takeShips(
                    FlightWriter.of(world.reader), flight.id(), flight.routeCounter())));
    concealsTheOwnDrive(shownTo(world.reader));
  }

  @Test
  void anEndedFlightNamesOnlyTheChosenDrive() {
    UUID entry =
        as(world.manager, () -> ending.abandon(world.manager, flight.id(), flight.routeCounter()));

    concealsTheOwnDrive(
        told(world.reader, () -> flights.ended(world.missionId, world.routeId, entry)));
  }

  private void concealsTheOwnDrive(@NotNull String answer) {
    assertThat(answer).contains(chosen.toString()).doesNotContain(own.toString(), ownName);
  }

  @NotNull
  private String copied() {
    UUID copy =
        as(
            world.reader,
            () ->
                saved
                    .save(world.reader, new SavedRouteCreateRequest(current(), "Copy", null, null))
                    .id());
    return jdbc.queryForObject(
        "SELECT request::text || ships::text FROM trade_route_saved WHERE id = ?",
        String.class,
        copy);
  }

  @NotNull
  private RouteBase current() {
    MemberFlight now = flights.show(world.missionId, world.routeId);
    return new RouteBase(null, null, now.id(), now.routeCounter());
  }

  @NotNull
  private String shownTo(@NotNull JobOwner member) {
    return told(member, () -> flights.show(world.missionId, world.routeId));
  }

  @NotNull
  private String told(@NotNull JobOwner member, @NotNull Supplier<Object> call) {
    return json.writeValueAsString(as(member, call));
  }
}
