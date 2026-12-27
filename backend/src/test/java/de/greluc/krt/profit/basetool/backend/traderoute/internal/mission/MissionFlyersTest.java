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

import static de.greluc.krt.profit.basetool.backend.support.StatementCounter.preparedBy;
import static de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionFlightWorld.as;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionCrew;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownUnit;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.MissionFlightDesk;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import jakarta.persistence.EntityManager;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Who flies a mission route: the list of the routes tells each viewer what the write allows them,
 * and marks as theirs the ships they fly (REQ-TRADE-113, REQ-TRADE-137, REQ-TRADE-162).
 */
@SpringBootTest
class MissionFlyersTest {

  @Autowired private ApplicationContext context;
  @Autowired private MissionRouteViews views;
  @Autowired private MissionRouteService routes;
  @Autowired private MissionFlightDesk desk;
  @Autowired private MissionFlights flights;
  @Autowired private FlightEnding ending;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private EntityManager entities;
  @Autowired private PlatformTransactionManager transactions;
  @Autowired private JdbcTemplate jdbc;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final Map<String, JobOwner> viewers = new LinkedHashMap<>();
  private MissionFlightWorld world;
  private UUID otherUnit;

  /** Gives the fleet's unit a hangar ship and the mission a second unit with a crew of its own. */
  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    HangarFixtures accounts =
        HangarFixtures.of(context).withTag("Flyers" + UUID.randomUUID()).withCommitted(committed);
    User owner = accounts.member("owner");
    User responsible = accounts.member("responsible");
    User outside = accounts.member("outside");
    ShipType hauler = shipTypes.findById(shipTypeOfTheFleet()).orElseThrow();
    jdbc.update(
        "UPDATE mission_unit SET ship_id = ? WHERE id = ?",
        accounts.ship(owner, hauler).getId(),
        world.unitId);
    otherUnit = unitWithCrew(hauler.getId(), outside.getId());
    viewers.put("manager", world.manager);
    viewers.put("responsible", MissionFlightWorld.web(responsible.getId()));
    viewers.put("owner", MissionFlightWorld.web(owner.getId()));
    viewers.put("crew", world.pilot);
    viewers.put("outside", MissionFlightWorld.web(outside.getId()));
    viewers.put("reader", world.reader);
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void theOwnerOfTheShipFliesItWhileNobodyIsResponsible() {
    assertThat(whoFlies()).containsExactly("manager", "owner", "crew");
    assertThat(whoMayWrite(world.unitId)).isEqualTo(whoFlies());
    assertThat(whoseShip()).containsExactly("owner", "crew");
    assertThat(whoseUnit(world.unitId)).isEqualTo(whoseShip());
  }

  @Test
  void whoeverIsResponsibleFliesInsteadOfTheOwner() {
    jdbc.update(
        "UPDATE mission_unit SET responsible_user_id = ? WHERE id = ?",
        viewers.get("responsible").memberId(),
        world.unitId);

    assertThat(whoFlies()).containsExactly("manager", "responsible", "crew");
    assertThat(whoMayWrite(world.unitId)).isEqualTo(whoFlies());
    assertThat(whoseShip()).containsExactly("responsible", "crew");
    assertThat(whoseUnit(world.unitId)).isEqualTo(whoseShip());
    assertThat(whoseUnit(otherUnit)).containsExactly("outside");
  }

  @Test
  void theUnitsAFlightStartedWithFlyItAfterTheFleetChanged() {
    MemberFlight flight =
        as(
            world.pilot,
            () -> flights.start(world.pilot, world.missionId, world.routeId, UUID.randomUUID()));

    giveTheRouteTo(otherUnit);

    assertThat(whoFlies()).containsExactly("manager", "owner", "crew");
    assertThat(whoFliesByTheFlight()).isEqualTo(whoFlies());
    assertThat(whoMayWrite(world.unitId)).isEqualTo(whoFlies());
    assertThat(whoseShip()).containsExactly("outside");

    as(world.manager, () -> ending.abandon(world.manager, flight.id(), flight.routeCounter()));

    assertThat(whoFlies()).containsExactly("manager", "outside");
    assertThat(whoMayWrite(otherUnit)).isEqualTo(whoFlies());
  }

  @Test
  void theListTellsThatTheMissionIsOver() {
    assertThat(listFor(world.reader).frozen()).isFalse();

    jdbc.update("UPDATE mission SET status = 'COMPLETED' WHERE id = ?", world.missionId);

    assertThat(listFor(world.reader).frozen()).isTrue();
  }

  @Test
  void theListAsksOnceForAllItsRoutes() throws Exception {
    listFor(world.pilot);
    long forOne = preparedBy(() -> listFor(world.pilot));

    copyTheRoute(3);

    assertThat(listFor(world.pilot).routes()).hasSize(4).allMatch(MissionRouteSummary::flies);
    assertThat(preparedBy(() -> listFor(world.pilot))).isEqualTo(forOne);
  }

  @NotNull
  private List<String> whoFlies() {
    return those(viewer -> listFor(viewer).routes().getFirst().flies());
  }

  @NotNull
  private List<String> whoFliesByTheFlight() {
    return those(viewer -> {
      MemberFlight shown = as(viewer, () -> flights.show(world.missionId, world.routeId));
      return shown.mission() != null && shown.mission().flies();
    });
  }

  @NotNull
  private List<String> whoMayWrite(@NotNull UUID unitId) {
    List<FlownUnit> fleet = List.of(new FlownUnit(unitId, null, false, false));
    return those(viewer ->
        as(
            viewer,
            () -> {
              try {
                desk.requireFlyer(world.routeId, fleet, viewer.memberId());
                return true;
              } catch (AccessDeniedException _) {
                return false;
              }
            }));
  }

  @NotNull
  private List<String> whoseShip() {
    return those(viewer -> listFor(viewer).routes().getFirst().ships().getFirst().aboard());
  }

  @NotNull
  private List<String> whoseUnit(@NotNull UUID unitId) {
    return those(viewer ->
        listFor(viewer).units().stream()
            .anyMatch(unit -> unit.id().equals(unitId) && unit.aboard()));
  }

  @NotNull
  private List<String> those(@NotNull Predicate<JobOwner> asked) {
    return viewers.entrySet().stream()
        .filter(viewer -> asked.test(viewer.getValue()))
        .map(Map.Entry::getKey)
        .toList();
  }

  @NotNull
  private MissionRoutesResponse listFor(@NotNull JobOwner viewer) {
    return as(viewer, () -> views.list(world.missionId));
  }

  private void copyTheRoute(int copies) {
    jdbc.update(
        """
        INSERT INTO trade_route_mission
        SELECT (jsonb_populate_record(r, jsonb_build_object(
          'id', gen_random_uuid(), 'order_index', r.order_index + n))).*
        FROM trade_route_mission r, generate_series(1, ?) n WHERE r.id = ?
        """,
        copies,
        world.routeId);
  }

  private void giveTheRouteTo(@NotNull UUID unitId) {
    RouteBase plan =
        new RouteBase(
            as(world.manager, () -> world.ended(world.manager, world.newRoute())).id(), 0);
    as(
        world.manager,
        () -> {
          routes.replaceContent(
              world.manager,
              world.missionId,
              world.routeId,
              new MissionRouteContentRequest(plan, 0L, List.of(unitId), null));
          return true;
        });
  }

  @NotNull
  private UUID shipTypeOfTheFleet() {
    return jdbc.queryForObject(
        "SELECT ship_type_id FROM mission_unit WHERE id = ?", UUID.class, world.unitId);
  }

  @NotNull
  private UUID unitWithCrew(@NotNull UUID shipType, @NotNull UUID memberId) {
    return new TransactionTemplate(transactions)
        .execute(_ -> {
          Mission mission = entities.find(Mission.class, world.missionId);
          MissionUnit unit = new MissionUnit();
          unit.setMission(mission);
          unit.setName("Beta");
          unit.setShipType(entities.find(ShipType.class, shipType));
          entities.persist(unit);
          MissionParticipant participant = new MissionParticipant();
          participant.setMission(mission);
          participant.setUser(entities.find(User.class, memberId));
          entities.persist(participant);
          MissionCrew crew = new MissionCrew();
          crew.setMissionUnit(unit);
          crew.setParticipant(participant);
          entities.persist(crew);
          entities.flush();
          return unit.getId();
        });
  }
}
