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
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightChanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightProgress;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.EquippedShip;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.awaitility.Awaitility;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

/**
 * A fleet that flies another drive than its hangar ship's loadout brings: a member outside the
 * mission's circle sees the chosen one and never learns the other (REQ-TRADE-104, REQ-TRADE-137).
 */
@SpringBootTest
class MissionFlightChosenDriveTest {

  private static final UUID OWN = UUID.randomUUID();
  private static final UUID CHOSEN = UUID.randomUUID();
  private static final String REASON = DriveEstimate.STALE_LOADOUT_ENTRY.name();

  @Autowired private ApplicationContext context;
  @Autowired private MissionFlights flights;
  @Autowired private MissionRouteJobs plans;
  @Autowired private MissionRouteService routes;
  @Autowired private RouteJobs jobs;
  @Autowired private FlightChanges changes;
  @Autowired private FlightProgress progress;
  @Autowired private FlightEnding ending;
  @Autowired private SavedRouteService saved;
  @Autowired private UserRepository users;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;
  @MockitoBean private ShipDrives drives;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private MissionFlightWorld world;
  private MemberFlight flight;

  /** Plans, stores and starts the route with a chosen drive; the reader leads the unit. */
  @BeforeEach
  void setUp() {
    when(drives.flownWith(anyList()))
        .thenAnswer(call ->
            Collections.nCopies(
                call.<List<EquippedShip>>getArgument(0).size(),
                drive(OWN, DriveSource.LOADOUT, TestDrives.TS_2)));
    when(drives.effectiveOf(anyList()))
        .thenAnswer(call ->
            call.<List<ShipDriveQuery>>getArgument(0).stream()
                .map(MissionFlightChosenDriveTest::driveOf)
                .toList());
    world = new MissionFlightWorld(context, committed);
    jdbc.update(
        "UPDATE mission_unit SET responsible_user_id = ?, ship_id = ? WHERE id = ?",
        world.reader.memberId(),
        hangarShip(),
        world.unitId);
    storePlanWithChosenDrive();
    flight = as(world.pilot, () -> flights.start(world.pilot, world.missionId, world.routeId));
    assertThat(
            jdbc.queryForObject(
                "SELECT request #>> '{ships,0,values,drive,itemId}' FROM trade_route_flight"
                    + " WHERE id = ?",
                String.class,
                flight.id()))
        .isEqualTo(OWN.toString());
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void theFlightNamesOnlyTheChosenDrive() {
    concealsTheOwnDrive(shownTo(world.reader));
    assertThat(shownTo(world.pilot)).contains(OWN.toString(), CHOSEN.toString());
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

  private static void concealsTheOwnDrive(@NotNull String answer) {
    assertThat(answer).contains(CHOSEN.toString()).doesNotContain(OWN.toString(), REASON);
  }

  private void storePlanWithChosenDrive() {
    UUID job =
        as(
            world.manager,
            () ->
                plans
                    .plan(
                        world.manager,
                        world.missionId,
                        world.routeId,
                        new MissionRoutePlanRequest(
                            List.of(new MissionFleetEntry(world.unitId, null, 0, CHOSEN)), null))
                    .id());
    as(
        world.manager,
        () ->
            Awaitility.await()
                .pollInSameThread()
                .until(
                    () -> jobs.read(job, world.manager).status(),
                    status -> status == RouteJobStatus.COMPLETED));
    as(
        world.manager,
        () -> {
          routes.replaceContent(
              world.manager,
              world.missionId,
              world.routeId,
              new MissionRouteContentRequest(
                  new RouteBase(job, 0), 0L, List.of(world.unitId), null));
          return true;
        });
  }

  /** Puts a ship of the unit's type into the pilot's hangar. */
  @NotNull
  private UUID hangarShip() {
    UUID type =
        jdbc.queryForObject(
            "SELECT ship_type_id FROM mission_unit WHERE id = ?", UUID.class, world.unitId);
    return HangarFixtures.of(context)
        .ship(
            users.findById(world.pilot.memberId()).orElseThrow(),
            shipTypes.findById(type).orElseThrow())
        .getId();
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

  @NotNull
  private static ShipDrive driveOf(@NotNull ShipDriveQuery query) {
    return CHOSEN.equals(query.chosenDriveId())
        ? drive(CHOSEN, DriveSource.CHOSEN, TestDrives.BEACON)
        : TestDrives.known(TestDrives.HURACAN);
  }

  @NotNull
  private static ShipDrive drive(
      @NotNull UUID item, @NotNull DriveSource source, @NotNull QuantumDrive values) {
    return new ShipDrive.Known(
        values,
        item,
        source,
        false,
        source == DriveSource.LOADOUT ? Set.of(DriveEstimate.STALE_LOADOUT_ENTRY) : Set.of(),
        null);
  }
}
