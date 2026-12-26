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

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.exchange.RouteToolSwitchRow;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteService;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.awaitility.Awaitility;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * A mission route pulled in without a fleet, whose third ship counts with the drive of its owner's
 * loadout: a reader outside the mission's circle never learns that drive (REQ-TRADE-104,
 * REQ-TRADE-105).
 */
@SpringBootTest
class MissionRouteWithoutFleetTest {

  private static final String FROM_LOADOUT = '"' + DriveSource.LOADOUT.name() + '"';
  private static final int GIGAMETRES = 40;

  @Autowired private ApplicationContext context;
  @Autowired private MissionRouteViews views;
  @Autowired private MissionRouteJobs plans;
  @Autowired private MissionRouteService routes;
  @Autowired private MissionFlights flights;
  @Autowired private FlightEnding ending;
  @Autowired private SystemSettings settings;
  @Autowired private RouteJobs jobs;
  @Autowired private SavedRouteService saved;
  @Autowired private UnitRouteService unitRoutes;
  @Autowired private SharedRouteService shared;
  @Autowired private UserRepository users;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private RouteToolSwitchRow tool;
  private MissionFlightWorld world;
  private UUID shipType;
  private UUID fitted;
  private UUID factory;
  private RouteBase computed;

  /** Computes a route for two ships of a type and a hangar ship of the manager. */
  @BeforeEach
  void setUp() {
    tool = new RouteToolSwitchRow(jdbc);
    settings.putSettingValue(RouteToolSwitchRow.KEY, "true");
    world = new MissionFlightWorld(context, committed);
    FittedDrives drives = new FittedDrives(context, committed);
    fitted = drives.drive("Fitted drive " + UUID.randomUUID(), TestDrives.BEACON);
    factory = drives.drive("Factory drive " + UUID.randomUUID(), TestDrives.TS_2);
    shipType =
        jdbc.queryForObject(
            "SELECT ship_type_id FROM mission_unit WHERE id = ?", UUID.class, world.unitId);
    drives.slotIn(shipType);
    jdbc.update(
        "UPDATE ship_type_loadout_port SET game_item_id = ? WHERE ship_type_id = ?",
        factory,
        shipType);
    UUID ship =
        HangarFixtures.of(context)
            .ship(account(world.manager), shipTypes.findById(shipType).orElseThrow())
            .getId();
    drives.fit(ship, fitted);
    world.market.apart(world.market.a, world.market.c, GIGAMETRES);
    RouteEdit route =
        new RouteEdit(
            null,
            JobsForSaving.REQUEST.withShips(
                List.of(
                    new RouteShipEntry(shipType, 2, null, null, 0, null, null, null),
                    new RouteShipEntry(null, null, ship, null, 0, null, null, null))),
            MissionFlightWorld.stops(world.market.a, world.market.c),
            null,
            null);
    computed = new RouteBase(as(world.manager, () -> world.ended(world.manager, route)).id(), 0);
  }

  @AfterEach
  void switchOff() {
    tool.restore();
    world.close();
  }

  @ParameterizedTest
  @EnumSource(Source.class)
  void theListAndTheRouteNameTheDriveOnlyWithinTheCircle(@NotNull Source source) {
    UUID route = pulledInFrom(source);

    conceals(told(world.reader, () -> views.list(world.missionId)));
    conceals(told(world.reader, () -> views.read(world.missionId, route)));
    names(told(world.pilot, () -> views.read(world.missionId, route)));
  }

  @Test
  void theDriveAloneMakesTheRouteAnEstimateOnlyWithinTheCircle() {
    UUID route = pulledInFrom(Source.COMPUTED);
    jdbc.update(EstimatedByDrive.ALONE_IN.formatted("trade_route_mission"), route);

    assertThat(as(world.reader, () -> views.read(world.missionId, route)).plan().estimated())
        .isFalse();
    assertThat(as(world.pilot, () -> views.read(world.missionId, route)).plan().estimated())
        .isTrue();
  }

  @ParameterizedTest
  @EnumSource(Source.class)
  void theOpenedRouteNamesTheDriveOnlyWithinTheCircle(@NotNull Source source) {
    UUID route = pulledInFrom(source);

    conceals(json.writeValueAsString(opened(world.reader, route)));
    names(json.writeValueAsString(opened(world.pilot, route)));
  }

  @ParameterizedTest
  @EnumSource(Source.class)
  void aCopyOutsideTheCircleFliesTheDriveOfTheTypeInItsOwnTime(@NotNull Source source) {
    UUID route = pulledInFrom(source);

    RouteJob outside = copied(world.reader, route);
    conceals(json.writeValueAsString(outside));
    assertThat(outside.ships())
        .hasSize(3)
        .allSatisfy(ship -> assertThat(ship.driveItemId()).isEqualTo(factory));
    conceals(savedFrom(outside, world.reader));

    RouteJob within = copied(world.pilot, route);
    names(json.writeValueAsString(within));
    assertThat(secondsOf(outside)).isPositive().isLessThan(secondsOf(within));
  }

  @ParameterizedTest
  @EnumSource(Source.class)
  void theFlightAndItsHistoryNameNoDriveOutsideTheCircle(@NotNull Source source) {
    UUID route = pulledInFrom(source);
    MemberFlight flight =
        as(
            world.manager,
            () -> flights.start(world.manager, world.missionId, route, UUID.randomUUID()));

    conceals(told(world.reader, () -> flights.show(world.missionId, route)));
    names(told(world.pilot, () -> flights.show(world.missionId, route)));

    UUID entry =
        as(world.manager, () -> ending.abandon(world.manager, flight.id(), flight.routeCounter()));
    conceals(told(world.reader, () -> flights.ended(world.missionId, route, entry)));
    conceals(told(world.pilot, () -> flights.ended(world.missionId, route, entry)));
  }

  private void conceals(@NotNull String answer) {
    assertThat(answer)
        .contains(shipType.toString())
        .doesNotContain(fitted.toString(), FROM_LOADOUT);
  }

  private void names(@NotNull String answer) {
    assertThat(answer).contains(fitted.toString(), FROM_LOADOUT);
  }

  @NotNull
  private UUID pulledInFrom(@NotNull Source source) {
    return as(world.manager, () -> routes.add(world.manager, world.missionId, requestFrom(source)));
  }

  @NotNull
  private MissionRouteCreateRequest requestFrom(@NotNull Source source) {
    return switch (source) {
      case COMPUTED ->
          new MissionRouteCreateRequest(1L, computed, null, null, null, null, "Haul", null, null);
      case SAVED -> {
        UUID id =
            saved
                .save(world.manager, new SavedRouteCreateRequest(computed, "Mine", null, null))
                .id();
        yield new MissionRouteCreateRequest(1L, null, id, null, null, null, "Haul", null, null);
      }
      case UNIT -> {
        UUID id =
            unitRoutes
                .add(
                    world.manager,
                    new UnitRouteCreateRequest(unit(), computed, null, "Ours", null, null))
                .id();
        yield new MissionRouteCreateRequest(1L, null, null, id, null, null, "Haul", null, null);
      }
      case SHARED -> {
        String code =
            shared
                .share(world.manager, new SharedRouteCreateRequest(computed, null, "Sent", null))
                .code();
        yield new MissionRouteCreateRequest(1L, null, null, null, code, null, "Haul", null, null);
      }
    };
  }

  /** Commits an org unit the manager belongs to. */
  @NotNull
  private UUID unit() {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    UUID id =
        committed.orgUnit(
            OrgUnitFixtures.persistedSquadron(
                    context.getBean(SquadronRepository.class), "Pull " + tag, "P" + tag, null)
                .getId());
    OrgUnitFixtures.persistedMembership(
        context.getBean(OrgUnitMembershipRepository.class), account(world.manager), id);
    return id;
  }

  @NotNull
  private User account(@NotNull JobOwner member) {
    return users.findById(member.memberId()).orElseThrow();
  }

  @NotNull
  private RouteJob opened(@NotNull JobOwner member, @NotNull UUID route) {
    return ended(member, () -> plans.open(member, world.missionId, route));
  }

  @NotNull
  private RouteJob copied(@NotNull JobOwner member, @NotNull UUID route) {
    return ended(member, () -> plans.copy(member, world.missionId, route));
  }

  @NotNull
  private RouteJob ended(@NotNull JobOwner member, @NotNull Supplier<RouteJob> start) {
    UUID job = as(member, start).id();
    return as(
        member,
        () ->
            Awaitility.await()
                .pollInSameThread()
                .until(
                    () -> jobs.read(job, member),
                    read -> read.status() == RouteJobStatus.COMPLETED));
  }

  @NotNull
  private String savedFrom(@NotNull RouteJob job, @NotNull JobOwner member) {
    UUID copy =
        as(
            member,
            () ->
                saved
                    .save(
                        member,
                        new SavedRouteCreateRequest(new RouteBase(job.id(), 0), "Copy", null, null))
                    .id());
    return jdbc.queryForObject(
        "SELECT request::text || ships::text FROM trade_route_saved WHERE id = ?",
        String.class,
        copy);
  }

  private static double secondsOf(@NotNull RouteJob job) {
    return job.result().routes().getFirst().seconds();
  }

  @NotNull
  private String told(@NotNull JobOwner member, @NotNull Supplier<Object> call) {
    return json.writeValueAsString(as(member, call));
  }

  /** What the manager pulls the route in from. */
  private enum Source {
    COMPUTED,
    SAVED,
    UNIT,
    SHARED
  }
}
