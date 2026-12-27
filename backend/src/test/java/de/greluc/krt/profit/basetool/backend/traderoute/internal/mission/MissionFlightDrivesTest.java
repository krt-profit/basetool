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
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.util.Set;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * What a member who flies for a mission without belonging to its circle learns about the loadouts
 * of its ships (REQ-TRADE-104, REQ-TRADE-105): nothing.
 */
@SpringBootTest
class MissionFlightDrivesTest {

  private static final UUID LOADOUT_DRIVE = UUID.randomUUID();
  private static final String REASON = DriveEstimate.STALE_LOADOUT_ENTRY.name();

  @Autowired private ApplicationContext context;
  @Autowired private MissionFlights flights;
  @Autowired private FlightEnding ending;
  @Autowired private SavedRouteService saved;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private MissionFlightWorld world;
  private MemberFlight flight;

  /**
   * Makes the reader responsible for the unit, whose ship from the pilot's hangar flies the drive
   * of its loadout; its type has none of its own.
   */
  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    jdbc.update(
        "UPDATE mission_unit SET responsible_user_id = ? WHERE id = ?",
        world.reader.memberId(),
        world.unitId);
    FittedDrives drives = new FittedDrives(context, committed);
    world.flyPilotsShip(drives, drives.drive("Drive " + UUID.randomUUID(), TestDrives.BEACON));
    world.storePlan(null);
    flight =
        as(
            world.pilot,
            () -> flights.start(world.pilot, world.missionId, world.routeId, UUID.randomUUID()));
    jdbc.update(
        "UPDATE trade_route_flight SET ships = jsonb_set(ships, '{0,values,drive}', ?::jsonb)"
            + " WHERE id = ?",
        json.writeValueAsString(
            new RouteShipDrive(
                LOADOUT_DRIVE,
                DriveSource.LOADOUT,
                false,
                Set.of(DriveEstimate.STALE_LOADOUT_ENTRY),
                TestDrives.BEACON,
                null)),
        flight.id());
    jdbc.update(
        "UPDATE trade_route_flight"
            + " SET request = jsonb_set(request, '{ships,0,values}', ships #> '{0,values}')"
            + " WHERE id = ?",
        flight.id());
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void theAnswerOfAnEditNamesTheDriveOnlyWithinTheCircle() {
    RouteJob outside = edited(world.reader);

    assertThat(json.writeValueAsString(outside)).doesNotContain(LOADOUT_DRIVE.toString(), REASON);
    assertThat(outside.result().routes().getFirst().estimated()).isTrue();
    assertThat(outside.ships()).singleElement().returns(null, ship -> ship.values().drive());
    assertThat(stored("request::text || ships::text", "trade_route_flight", flight.id()))
        .contains("\"itemId\": \"" + LOADOUT_DRIVE + "\"");
    assertThat(
            stored(
                "request #>> '{ships,0,values,drive,itemId}'", "trade_route_flight", flight.id()))
        .isEqualTo(LOADOUT_DRIVE.toString());

    assertThat(json.writeValueAsString(edited(world.pilot))).contains(LOADOUT_DRIVE.toString());
  }

  @Test
  void theFlightTellsWhyItIsAnEstimateOnlyWithinTheCircle() {
    assertThat(shownTo(world.reader)).doesNotContain(LOADOUT_DRIVE.toString(), REASON);
    assertThat(shownTo(world.pilot)).contains(LOADOUT_DRIVE.toString(), REASON);
  }

  @Test
  void onceTheOwnerLeavesOnlyTheySeeTheirDrive() {
    assertThat(shownTo(world.manager)).contains(LOADOUT_DRIVE.toString(), REASON);

    world.dismissPilot();
    jdbc.update(
        "DELETE FROM mission_participant WHERE mission_id = ? AND user_id = ?",
        world.missionId,
        world.pilot.memberId());

    assertThat(shownTo(world.manager)).doesNotContain(LOADOUT_DRIVE.toString(), REASON);
    assertThat(shownTo(world.pilot)).contains(LOADOUT_DRIVE.toString(), REASON);
  }

  @Test
  void onceTheUnitHasAnotherShipOnlyTheOwnerSeesTheDriveOfTheFlownOne() {
    FittedDrives drives = new FittedDrives(context, committed);
    UUID other = drives.drive("Other drive " + UUID.randomUUID(), TestDrives.TS_2);
    world.changePilotsShip(drives, other);

    assertThat(shownTo(world.manager)).doesNotContain(LOADOUT_DRIVE.toString(), REASON);
    assertThat(shownTo(world.pilot)).contains(LOADOUT_DRIVE.toString(), REASON);
  }

  @Test
  void theDriveAloneMakesTheFlightAnEstimateOnlyWithinTheCircle() {
    jdbc.update(EstimatedByDrive.ALONE_IN.formatted("trade_route_flight"), flight.id());

    assertThat(running(world.reader).route().estimated()).isFalse();
    MemberFlight seen = running(world.pilot);
    assertThat(seen.route().estimated()).isTrue();

    UUID entry =
        as(world.manager, () -> ending.abandon(world.manager, seen.id(), seen.routeCounter()));
    assertThat(
            as(world.pilot, () -> flights.ended(world.missionId, world.routeId, entry))
                .route()
                .estimated())
        .isFalse();
  }

  private MemberFlight running(@NotNull JobOwner member) {
    return as(member, () -> flights.show(world.missionId, world.routeId));
  }

  private String shownTo(@NotNull JobOwner member) {
    return json.writeValueAsString(running(member));
  }

  @Test
  void aCopyOutsideTheCircleFliesTheDriveOfTheType() {
    UUID outside = save(world.reader);
    UUID within = save(world.pilot);

    assertThat(stored("request::text || ships::text", "trade_route_saved", outside))
        .doesNotContain(LOADOUT_DRIVE.toString(), REASON);
    assertThat(stored("ships #>> '{0,values,drive,itemId}'", "trade_route_saved", outside))
        .isNull();
    assertThat(stored("ships #>> '{0,values,drive,itemId}'", "trade_route_saved", within))
        .isEqualTo(LOADOUT_DRIVE.toString());
  }

  private RouteJob edited(@NotNull JobOwner member) {
    return as(
        member,
        () ->
            world.ended(
                member,
                new RouteEdit(
                    current(),
                    null,
                    MissionFlightWorld.stops(world.market.a, world.market.b, world.market.c),
                    null,
                    null)));
  }

  private UUID save(@NotNull JobOwner member) {
    return as(
        member,
        () -> saved.save(member, new SavedRouteCreateRequest(current(), "Copy", null, null)).id());
  }

  private RouteBase current() {
    MemberFlight now = flights.show(world.missionId, world.routeId);
    return new RouteBase(null, null, now.id(), now.routeCounter());
  }

  private String stored(@NotNull String column, @NotNull String table, @NotNull UUID id) {
    return jdbc.queryForObject(
        "SELECT " + column + " FROM " + table + " WHERE id = ?", String.class, id);
  }
}
