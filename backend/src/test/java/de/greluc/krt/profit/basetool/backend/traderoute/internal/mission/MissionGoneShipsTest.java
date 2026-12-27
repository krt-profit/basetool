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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.GoneShips;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
 * A mission route and its flight forget a ship that left the hangar, and nobody notices
 * (REQ-TRADE-104, REQ-TRADE-154).
 */
@SpringBootTest
class MissionGoneShipsTest {

  private static final UUID LOADOUT_DRIVE = UUID.randomUUID();

  @Autowired private ApplicationContext context;
  @Autowired private MissionFlights flights;
  @Autowired private MissionRouteViews views;
  @Autowired private GoneShips goneShips;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final List<RuntimeException> failures = new ArrayList<>();
  private MissionFlightWorld world;
  private UUID flightId;

  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    flightId =
        as(
                world.pilot,
                () -> flights.start(world.pilot, world.missionId, world.routeId, UUID.randomUUID()))
            .id();
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void everyReaderSeesTheSameAfterwards_andNoCounterMoves() {
    UUID ship = UUID.randomUUID();
    planWith(ship, true);
    List<String> seen = seenByAll();
    List<Map<String, Object>> rows = rowsWithoutFleets();
    int told = world.audited().size();

    assertThat(goneShips.forget(failures::add)).isEqualTo(1);

    assertThat(failures).isEmpty();
    assertThat(fleets()).doesNotContain(ship.toString()).contains("\"withLoadout\": true");
    assertThat(seenByAll()).isEqualTo(seen);
    assertThat(rowsWithoutFleets()).isEqualTo(rows);
    assertThat(world.audited()).hasSize(told);
    assertThat(shownTo(world.reader))
        .contains(FleetChange.SHIP_SWAPPED.name())
        .doesNotContain(LOADOUT_DRIVE.toString());
    assertThat(shownTo(world.pilot)).doesNotContain(LOADOUT_DRIVE.toString());
    assertThat(shownTo(world.manager, Roles.ADMIN)).contains(LOADOUT_DRIVE.toString());
    assertThat(goneShips.forget(failures::add)).isZero();
  }

  @Test
  void aRowStoredWithoutTheFlagHidesTheDriveAsWell() {
    planWith(UUID.randomUUID(), false);
    assertThat(fleets()).doesNotContain("withLoadout");
    assertThat(shownTo(world.reader)).doesNotContain(LOADOUT_DRIVE.toString());

    assertThat(goneShips.forget(failures::add)).isEqualTo(1);

    assertThat(shownTo(world.reader)).doesNotContain(LOADOUT_DRIVE.toString());
  }

  @Test
  void aShipThatIsStillInTheHangarStays() {
    HangarFixtures hangar =
        HangarFixtures.of(context).withTag("Stays" + UUID.randomUUID()).withCommitted(committed);
    User owner = hangar.member("owner");
    ShipType type = hangar.shipType("hauler", true);
    UUID ship = hangar.ship(owner, type).getId();
    planWith(ship, true);
    String before = fleets();

    assertThat(goneShips.forget(failures::add)).isZero();

    assertThat(fleets()).isEqualTo(before).contains(ship.toString());
  }

  /** Lets the plan and its flight count with a hangar ship on the drive of its loadout. */
  private void planWith(@NotNull UUID ship, boolean flagged) {
    String drive =
        json.writeValueAsString(
            new RouteShipDrive(
                LOADOUT_DRIVE, DriveSource.LOADOUT, false, Set.of(), TestDrives.BEACON, null));
    String member =
        flagged
            ? "(fleet -> 0) || '{\"withLoadout\": true}'::jsonb"
            : "((fleet -> 0) - 'withLoadout')";
    for (Map.Entry<String, UUID> row :
        Map.of("trade_route_mission", world.routeId, "trade_route_flight", flightId).entrySet()) {
      jdbc.update(
          "UPDATE "
              + row.getKey()
              + " SET fleet = jsonb_build_array("
              + member
              + " || jsonb_build_object('hangarShipId', ?::text)),"
              + " ships = jsonb_set(ships, '{0,values,drive}', ?::jsonb) WHERE id = ?",
          ship.toString(),
          drive,
          row.getValue());
    }
    jdbc.update(
        "UPDATE trade_route_flight SET fleet = jsonb_set(fleet, '{0,loadoutDrive}', 'true'),"
            + " request = jsonb_set(request, '{ships,0,values}', ships #> '{0,values}')"
            + " WHERE id = ?",
        flightId);
  }

  @NotNull
  private List<String> seenByAll() {
    return List.of(
        shownTo(world.reader),
        shownTo(world.pilot),
        shownTo(world.manager),
        shownTo(world.manager, Roles.ADMIN));
  }

  /** The list of the mission's routes and the running flight as one member reads them. */
  @NotNull
  private String shownTo(@NotNull JobOwner member) {
    return shownTo(member, Roles.KRT_MEMBER);
  }

  @NotNull
  private String shownTo(@NotNull JobOwner member, @NotNull String role) {
    return as(
        member,
        () ->
            json.writeValueAsString(views.list(world.missionId))
                + json.writeValueAsString(flights.show(world.missionId, world.routeId)),
        role);
  }

  @NotNull
  private String fleets() {
    return jdbc.queryForObject(
        "SELECT r.fleet::text || f.fleet::text FROM trade_route_mission r"
            + " JOIN trade_route_flight f ON f.mission_route_id = r.id WHERE r.id = ?",
        String.class,
        world.routeId);
  }

  @NotNull
  private List<Map<String, Object>> rowsWithoutFleets() {
    return List.of(
        jdbc.queryForMap(
            "SELECT (to_jsonb(r) - 'fleet')::text FROM trade_route_mission r WHERE r.id = ?",
            world.routeId),
        jdbc.queryForMap(
            "SELECT (to_jsonb(f) - 'fleet')::text FROM trade_route_flight f WHERE f.id = ?",
            flightId));
  }
}
