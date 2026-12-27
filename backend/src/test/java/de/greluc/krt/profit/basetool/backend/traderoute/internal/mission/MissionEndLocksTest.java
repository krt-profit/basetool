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

import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionService;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionStructureService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserDeletionService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.CrossedMissionUnits;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.HeldRows;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import de.greluc.krt.profit.basetool.backend.support.MissionCopies;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightProgress;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The end of a mission whose routes are flown, beside the end of an account that ticked in them or
 * another write to its routes, and a write to its units beside such an end: neither waits for the
 * other in a circle (REQ-TRADE-137, REQ-SEC-046).
 */
@SpringBootTest
class MissionEndLocksTest {

  private static final String FLIGHT = "SELECT id FROM trade_route_flight WHERE id = ? FOR UPDATE";
  private static final String UNIT = "SELECT id FROM mission_unit WHERE id = ? FOR UPDATE";
  private static final String DONE = "done";

  @Autowired private ApplicationContext context;
  @Autowired private MissionFlights flights;
  @Autowired private MissionRouteService routes;
  @Autowired private MissionService missions;
  @Autowired private MissionStructureService units;
  @Autowired private FlightProgress progress;
  @Autowired private FlightEnding ending;
  @Autowired private UserAccountMergeService merges;
  @Autowired private UserDeletionService deletions;
  @Autowired private RoleRepository roles;
  @Autowired private JdbcTemplate jdbc;
  @MockitoBean private KeycloakService keycloakService;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private MissionFlightWorld world;
  private UUID surviving;
  private UUID admin;

  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    HangarFixtures accounts =
        HangarFixtures.of(context).withTag("Ends" + UUID.randomUUID()).withCommitted(committed);
    surviving = accounts.user("surviving", HangarFixtures.RANKED_OUTSIDE_KEYCLOAK).getId();
    admin =
        accounts
            .user("admin", user -> user.addRole(roles.findByCode(Roles.ADMIN).orElseThrow()))
            .getId();
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void aMissionEndsItsFlightsInTheOrderInWhichAMergeLocksThem() {
    UUID other = secondRoute();
    boolean isFirst = world.routeId.toString().compareTo(other.toString()) < 0;
    UUID firstRoute = isFirst ? world.routeId : other;
    UUID secondRoute = isFirst ? other : world.routeId;
    MemberFlight first = started(firstRoute);
    MemberFlight second = started(secondRoute);
    while (first.id().toString().compareTo(second.id().toString()) < 0) {
      UUID replaced = second.id();
      long counter = second.routeCounter();
      as(world.manager, () -> ending.abandon(world.manager, replaced, counter));
      second = started(secondRoute);
    }
    tick(first);
    tick(second);

    assertThat(together(second.id(), merging(), completing())).containsExactly(DONE, DONE);
    assertThat(running()).isZero();
  }

  @Test
  void aMissionEndsBesideTheMergeOfItsOwner() {
    MemberFlight flight = tickedByTheOwner();

    assertThat(together(flight.id(), merging(), completing())).containsExactly(DONE, DONE);
    assertThat(running()).isZero();
    assertThat(owner()).isEqualTo(surviving);
  }

  @Test
  void aMissionEndsBesideTheMergeOfItsPartyLead() {
    MemberFlight flight = started(world.routeId);
    tick(flight);
    jdbc.update(
        "UPDATE mission SET party_lead_user_id = ? WHERE id = ?",
        world.pilot.memberId(),
        world.missionId);

    assertThat(together(flight.id(), merging(), completing())).containsExactly(DONE, DONE);
    assertThat(running()).isZero();
  }

  @Test
  void aMissionEndsBesideTheDeletionOfItsOwner() {
    MemberFlight flight = tickedByTheOwner();
    jdbc.update("UPDATE app_user SET in_keycloak = false WHERE id = ?", world.pilot.memberId());

    assertThat(together(flight.id(), deletingTheAccount(), completing()))
        .containsExactly(DONE, DONE);
    assertThat(running()).isZero();
    assertThat(owner()).isNotNull().isNotEqualTo(world.pilot.memberId());
  }

  @Test
  void anAccountIsDeletedBesideItsMerge() {
    MemberFlight flight = tickedByTheOwner();
    jdbc.update("UPDATE app_user SET in_keycloak = false WHERE id = ?", world.pilot.memberId());

    assertThat(together(flight.id(), deletingTheAccount(), merging()))
        .containsExactly(DONE, NotFoundException.class.getSimpleName());
    assertThat(owner()).isNotNull().isNotEqualTo(world.pilot.memberId());
  }

  @Test
  void aShipIsAssignedBesideTheMergeOfItsOwner() {
    UUID ship = shipOfThePilot();

    assertThat(besideTheUnit(assigning(ship), merging())).containsExactly(DONE, DONE);
    assertThat(jdbc.queryForObject("SELECT owner_id FROM ship WHERE id = ?", UUID.class, ship))
        .isEqualTo(surviving);
    assertThat(
            jdbc.queryForObject(
                "SELECT responsible_user_id FROM mission_unit WHERE id = ? AND ship_id = ?",
                UUID.class,
                world.unitId,
                ship))
        .isEqualTo(surviving);
  }

  @Test
  void aUnitChangesItsResponsibleMemberBesideTheirMerge() {
    unit(null, world.pilot.memberId());

    assertThat(besideTheUnit(naming(surviving), merging())).containsExactly(DONE, DONE);
    assertThat(responsible()).isEqualTo(surviving);
  }

  @Test
  void aUnitSwapsTheShipOfALeavingMemberForTheMemberBesideTheirDeletion() {
    unit(shipOfThePilot(), null);
    jdbc.update("UPDATE app_user SET in_keycloak = false WHERE id = ?", world.pilot.memberId());

    assertThat(besideTheUnit(naming(world.pilot.memberId()), deletingTheAccount()))
        .containsExactly(DONE, DONE);
    assertThat(responsible()).isNull();
  }

  @Test
  void aMemberIsDeletedBesideTheMergeOfWhoeverIsResponsibleForTheirShip() {
    MemberFlight flight = started(world.routeId);
    tick(flight);
    UUID responsible = world.reader.memberId();
    jdbc.update(
        "UPDATE trade_route_flight_loading SET ticked_by = ?"
            + " WHERE flight_id = ? AND ticked_by IS NULL",
        responsible,
        flight.id());
    unit(shipOfThePilot(), responsible);
    jdbc.update("UPDATE app_user SET in_keycloak = false WHERE id = ?", world.pilot.memberId());

    assertThat(together(flight.id(), deletingTheAccount(), merging(responsible)))
        .containsExactly(DONE, DONE);
    assertThat(responsible()).isEqualTo(surviving);
  }

  @Test
  void aDeletionReleasesTheShipsOfAMemberInTheOrderOfTheirUnits() throws Exception {
    List<UUID> ships =
        Stream.of(shipOfThePilot(), shipOfThePilot())
            .sorted(Comparator.comparing(UUID::toString))
            .toList();
    CrossedMissionUnits crossed =
        CrossedMissionUnits.carrying(jdbc, committed, ships.getFirst(), ships.getLast());
    jdbc.update("UPDATE app_user SET in_keycloak = false WHERE id = ?", world.pilot.memberId());

    try (LockRace race = new LockRace(context.getBean(TransactionTemplate.class), jdbc)) {
      crossed.besideAUnitWriter(
          race,
          null,
          () -> {
            deletions.deleteUser(world.pilot.memberId());
            return DONE;
          });
    }

    assertThat(crossed.ships()).hasSize(2).containsOnlyNulls();
  }

  @Test
  void aMissionIsDeletedBesideTheMergeOfAUnitsResponsibleMember() {
    unit(null, world.pilot.memberId());
    MemberFlight flight = started(world.routeId);
    tick(flight);

    assertThat(together(flight.id(), deletingTheMission(), merging())).containsExactly(DONE, DONE);
    assertThat(running()).isZero();
  }

  @Test
  void aMissionIsDeletedBesideTheMergeOfItsSubMissionsOwner() {
    MemberFlight flight = started(world.routeId);
    tick(flight);
    UUID part =
        new MissionCopies(context, committed)
            .copy(
                world.missionId,
                UUID.randomUUID(),
                Map.of("parent_mission_id", world.missionId, "owner_id", world.pilot.memberId()));

    assertThat(together(flight.id(), deletingTheMission(), merging())).containsExactly(DONE, DONE);
    assertThat(owner(part)).isEqualTo(surviving);
  }

  @Test
  void aMissionIsDeletedBesideTheMergeOfItsOwner() {
    MemberFlight flight = tickedByTheOwner();

    assertThat(together(flight.id(), deletingTheMission(), merging())).containsExactly(DONE, DONE);
    assertThat(owner()).isNull();
  }

  @Test
  void aMissionIsDeletedBesideANewOrderOfItsRoutes() {
    MemberFlight flight = started(world.routeId);

    assertThat(together(flight.id(), deletingTheMission(), reordering()))
        .containsExactly(DONE, ObjectOptimisticLockingFailureException.class.getSimpleName());
  }

  /** Lets the first call wait for the mission unit before the second one starts. */
  @NotNull
  private List<String> besideTheUnit(
      @NotNull Callable<String> first, @NotNull Callable<String> second) {
    return new HeldRows(context).holding(List.of(first, second), UNIT, world.unitId);
  }

  /** Lets the first call wait for the flight before the second one starts. */
  @NotNull
  private List<String> together(
      @NotNull UUID flight, @NotNull Callable<String> first, @NotNull Callable<String> second) {
    return new HeldRows(context).holding(List.of(first, second), FLIGHT, flight);
  }

  @NotNull
  private Callable<String> merging() {
    return merging(world.pilot.memberId());
  }

  @NotNull
  private Callable<String> merging(@NotNull UUID member) {
    return () -> {
      try {
        merges.merge(member, surviving, admin);
        return DONE;
      } catch (NotFoundException refusal) {
        return refusal.getClass().getSimpleName();
      }
    };
  }

  /** Puts a ship on the unit and makes its owner responsible for it. */
  @NotNull
  private Callable<String> assigning(@NotNull UUID ship) {
    return editing(ship, world.pilot.memberId());
  }

  /** Makes a member responsible for the unit and leaves it without a ship. */
  @NotNull
  private Callable<String> naming(@NotNull UUID member) {
    return editing(null, member);
  }

  @NotNull
  private Callable<String> editing(@Nullable UUID ship, @NotNull UUID member) {
    return () ->
        as(
            world.manager,
            () -> {
              units.updateMissionUnit(
                  world.missionId,
                  world.unitId,
                  null,
                  "Alpha",
                  null,
                  ship,
                  false,
                  null,
                  member,
                  null);
              return DONE;
            });
  }

  /** Writes the unit's ship and responsible member as another edit has left them. */
  private void unit(@Nullable UUID ship, @Nullable UUID member) {
    jdbc.update(
        "UPDATE mission_unit SET ship_id = ?, responsible_user_id = ? WHERE id = ?",
        ship,
        member,
        world.unitId);
  }

  @Nullable
  private UUID responsible() {
    return jdbc.queryForObject(
        "SELECT responsible_user_id FROM mission_unit WHERE id = ?", UUID.class, world.unitId);
  }

  @NotNull
  private UUID shipOfThePilot() {
    HangarFixtures hangar =
        HangarFixtures.of(context).withTag("Ship" + UUID.randomUUID()).withCommitted(committed);
    User pilot =
        context.getBean(UserRepository.class).findById(world.pilot.memberId()).orElseThrow();
    return hangar.ship(pilot, hangar.shipType("hauler", true)).getId();
  }

  @NotNull
  private Callable<String> completing() {
    return () ->
        as(
            world.manager,
            () -> {
              missions.updateCoreSection(
                  world.missionId, "Flight", null, null, "COMPLETED", null, null, 0L);
              return DONE;
            });
  }

  @NotNull
  private Callable<String> deletingTheAccount() {
    return () -> {
      deletions.deleteUser(world.pilot.memberId());
      return DONE;
    };
  }

  @NotNull
  private Callable<String> deletingTheMission() {
    return () ->
        as(
            world.manager,
            () -> {
              missions.deleteMission(world.missionId);
              return DONE;
            });
  }

  @NotNull
  private Callable<String> reordering() {
    return () ->
        as(
            world.manager,
            () -> {
              try {
                routes.reorder(
                    world.missionId, new MissionRouteOrderRequest(1L, List.of(world.routeId)));
                return DONE;
              } catch (ObjectOptimisticLockingFailureException refusal) {
                return refusal.getClass().getSimpleName();
              }
            });
  }

  @NotNull
  private MemberFlight tickedByTheOwner() {
    MemberFlight flight = started(world.routeId);
    tick(flight);
    jdbc.update(
        "UPDATE mission SET owner_id = ? WHERE id = ?", world.pilot.memberId(), world.missionId);
    return flight;
  }

  @Nullable
  private UUID owner() {
    return owner(world.missionId);
  }

  /** Reads a mission's owner; {@code null} without one or without the mission. */
  @Nullable
  private UUID owner(@NotNull UUID mission) {
    return jdbc
        .queryForList("SELECT owner_id FROM mission WHERE id = ?", UUID.class, mission)
        .stream()
        .filter(Objects::nonNull)
        .findFirst()
        .orElse(null);
  }

  @NotNull
  private UUID secondRoute() {
    return as(
        world.manager,
        () ->
            routes.add(
                world.manager,
                world.missionId,
                new MissionRouteCreateRequest(
                    1L,
                    new RouteBase(world.ended(world.manager, world.newRoute()).id(), 0),
                    null,
                    null,
                    null,
                    List.of(world.unitId),
                    "Haul back",
                    null,
                    null)));
  }

  @NotNull
  private MemberFlight started(@NotNull UUID routeId) {
    return as(
        world.pilot, () -> flights.start(world.pilot, world.missionId, routeId, UUID.randomUUID()));
  }

  private void tick(@NotNull MemberFlight flight) {
    FlightLoadingJob job = flight.loadingJobs().getFirst();
    as(
        world.pilot,
        () ->
            progress.tick(
                FlightWriter.of(world.pilot),
                flight.id(),
                job.id(),
                new FlightTickRequest(true, null, null, job.version())));
  }

  private int running() {
    Integer count =
        jdbc.queryForObject(
            "SELECT count(*) FROM trade_route_flight f"
                + " JOIN trade_route_mission r ON r.id = f.mission_route_id WHERE r.mission_id = ?",
            Integer.class,
            world.missionId);
    return count == null ? 0 : count;
  }
}
