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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GatewayFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OrbitDistanceFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/** What the travel model reads of the stored starmap and when it hears of a change. */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class StoredTravelCatalogueIntegrationTest {

  private static final String SYSTEM = "Traveltest";
  private static final String FOLDER = "traveltest";

  @Autowired private StarmapObjectRepository objects;
  @Autowired private StarSystemRepository starSystems;
  @Autowired private OrbitRepository orbits;
  @Autowired private OrbitDistanceRepository distances;
  @Autowired private JumpPointEdgeRepository edges;
  @Autowired private SpaceStationRepository stations;
  @Autowired private TerminalRepository terminals;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TravelCatalogueReader catalogue;
  @Autowired private StarmapAdminService admin;
  @Autowired private ApplicationEvents events;

  private StarSystem system;

  @BeforeEach
  void setUp() {
    system = new StarSystem();
    system.setName(SYSTEM);
    system.setIsAvailableLive(true);
    starSystems.save(system);
  }

  @Test
  @DisplayName("a placed object carries its system, position and radii in metres")
  void aPlacedObjectCarriesItsGeometry() {
    StarmapObject moon =
        stored(object -> {
          object.setType("Moon");
          object.setObstructionRadius(275_000.0);
          object.setArrivalRadius(330_000.0);
        });

    assertThat(read(moon))
        .isEqualTo(
            new TravelObjectFacts(
                moon.getId(),
                null,
                TravelObjectKind.MOON,
                system.getId(),
                null,
                new StarmapPosition(1, 2, 3),
                275_000.0,
                330_000.0,
                true,
                null));
  }

  @Test
  @DisplayName("a jump point carries the largest ship its tunnel takes")
  void aJumpPointCarriesItsLargestShip() {
    assertThat(read(stored(object -> object.setLargestShipSize(LandingPadSize.XL))))
        .extracting(TravelObjectFacts::largestShipSize)
        .isEqualTo(LandingPadSize.XL);
  }

  @Test
  @DisplayName("a gateway names its jump point and the linked stations in its orbit")
  void aGatewayNamesItsObjects() {
    StarSystem beyond = new StarSystem();
    beyond.setName("Traveltest-Beyond");
    starSystems.save(beyond);
    Orbit here = orbit("Travel-Gate");
    Orbit there = orbit("Travel-Gate-Beyond");
    StarmapObject jumpPoint = stored(object -> object.setType("JumpPoint"));
    StarmapObject station = stored(_ -> {});
    link("orbit", here.getId(), jumpPoint);
    link("space_station", station("Travel-Gate-Station", here).getId(), station);
    station("Travel-Unlinked-Station", here);
    JumpPointEdge edge = new JumpPointEdge();
    edge.setOriginStarSystem(system);
    edge.setOriginOrbit(here);
    edge.setDestinationStarSystem(beyond);
    edge.setDestinationOrbit(there);
    edges.saveAndFlush(edge);

    assertThat(catalogue.read().gateways())
        .contains(
            new GatewayFacts(here.getId(), jumpPoint.getId(), List.of(station.getId())),
            new GatewayFacts(there.getId(), null, List.of()));
  }

  @ParameterizedTest
  @CsvSource({
    "Star,STAR",
    "Planet,PLANET",
    "Moon,MOON",
    "Outpost,GROUND_PLACE",
    "LandingZone,GROUND_PLACE",
    "PointOfInterest,GROUND_PLACE",
    "Manmade,STATION",
    "Manmade_VisibleOutsideRange,STATION",
    "JumpPoint,OTHER",
    ",OTHER"
  })
  @DisplayName("the kind follows the family of the game's object type")
  void theKindFollowsTheTypeFamily(String type, TravelObjectKind kind) {
    assertThat(read(stored(object -> object.setType(type))).kind()).isEqualTo(kind);
  }

  @Test
  @DisplayName("an object without a placement has no position, and an unknown system has no id")
  void anUnplacedObjectHasNoPosition() {
    StarmapObject unplaced =
        stored(object -> {
          object.setPositionX(null);
          object.setPositionY(null);
          object.setPositionZ(null);
          object.setStarSystem("nowhere");
        });

    TravelObjectFacts facts = read(unplaced);

    assertThat(facts.position()).isNull();
    assertThat(facts.starSystemId()).isNull();
    assertThat(facts.waypoint()).isFalse();
  }

  @Test
  @DisplayName("without a folder an object lies in the system of its UEX place or of its parent")
  void theSystemIsFoundLikeOnTheMap() {
    StarmapObject station = stored(object -> object.setStarSystem(null));
    StarmapObject shop =
        stored(object -> {
          object.setStarSystem(null);
          object.setParentId(station.getId());
        });
    link("space_station", station("Travel-Station", orbit("Travel-Orbit")).getId(), station);

    assertThat(read(station).starSystemId()).isEqualTo(system.getId());
    assertThat(read(shop).starSystemId()).isEqualTo(system.getId());
  }

  @Test
  @DisplayName("an ignored or retired object obstructs nothing")
  void anIgnoredOrRetiredObjectObstructsNothing() {
    StarmapObject ignored = stored(object -> object.setIgnoredAsObstacle(true));
    StarmapObject retired = stored(object -> object.setP4kDeletedAt(Instant.now()));
    StarmapObject unstated = stored(object -> object.setIgnoredAsObstacle(null));

    assertThat(read(ignored).obstructionRadius()).isNull();
    assertThat(read(retired).obstructionRadius()).isNull();
    assertThat(read(unstated).obstructionRadius()).isEqualTo(10.0);
  }

  @Test
  @DisplayName("a jump goes only over a visible destination that is open to quantum travel")
  void onlyAnOpenVisibleDestinationIsAWaypoint() {
    assertThat(read(stored(_ -> {})).waypoint()).isTrue();
    assertThat(read(stored(object -> object.setQuantumDestination(null))).waypoint()).isFalse();
    assertThat(read(stored(object -> object.setQuantumDestination(false))).waypoint()).isFalse();
    assertThat(read(stored(object -> object.setBlockTravel(true))).waypoint()).isFalse();
    assertThat(read(stored(object -> object.setHideInStarmap(true))).waypoint()).isFalse();
  }

  @Test
  @DisplayName("the objects come in the order of their ids")
  void theObjectsAreOrdered() {
    stored(_ -> {});
    stored(_ -> {});

    assertThat(catalogue.read().objects())
        .extracting(facts -> facts.id().toString())
        .isSortedAccordingTo(Comparator.naturalOrder());
  }

  @Test
  @DisplayName("a terminal names its place, then what the place lies at, and never the star")
  void aTerminalNamesItsObjectsNearestFirst() {
    StarmapObject star = stored(object -> object.setType("Star"));
    StarmapObject planet = stored(object -> object.setType("Planet"));
    StarmapObject station = stored(_ -> {});
    StarmapObject desk = stored(_ -> {});
    Orbit orbit = orbit("Travel-Orbit");
    link("star_system", system.getId(), star);
    link("orbit", orbit.getId(), planet);
    link("space_station", station("Travel-Station", orbit).getId(), station);
    Terminal terminal = terminal("Travel-Station", orbit);
    link("terminal", terminal.getId(), desk);

    assertThat(read(terminal))
        .isEqualTo(
            new TravelTerminalFacts(
                terminal.getId(),
                List.of(desk.getId(), station.getId()),
                List.of(planet.getId()),
                system.getId(),
                orbit.getId()));
    assertThat(read(station).orbitId()).isEqualTo(orbit.getId());
    assertThat(read(planet).orbitId()).isEqualTo(orbit.getId());
  }

  @Test
  @DisplayName("a terminal without a linked place names only its orbit")
  void anUnlinkedTerminalNamesItsOrbit() {
    Orbit orbit = orbit("Travel-Orbit");
    Terminal terminal = terminal("Travel-Nowhere", orbit);

    assertThat(read(terminal).placeObjectIds()).isEmpty();
    assertThat(read(terminal).surroundingObjectIds()).isEmpty();
    assertThat(read(terminal).orbitId()).isEqualTo(orbit.getId());
  }

  @Test
  @DisplayName("an object whose places name two orbits has none")
  void anAmbiguousOrbitIsLeftOut() {
    StarmapObject shared = stored(_ -> {});
    link("space_station", station("One", orbit("Travel-Orbit-1")).getId(), shared);
    link("space_station", station("Two", orbit("Travel-Orbit-2")).getId(), shared);

    assertThat(read(shared).orbitId()).isNull();
  }

  @Test
  @DisplayName("the orbit distances come per direction in gigametres")
  void theOrbitDistancesArePerDirection() {
    Orbit near = orbit("Travel-Orbit-1");
    Orbit far = orbit("Travel-Orbit-2");
    distance(near, far, 12);
    distance(far, near, 13);

    assertThat(catalogue.read().orbitDistances())
        .contains(
            new OrbitDistanceFacts(near.getId(), far.getId(), 12),
            new OrbitDistanceFacts(far.getId(), near.getId(), 13));
  }

  @Test
  @DisplayName("an admin's visibility override is announced, a repeated one is not")
  void aVisibilityOverrideIsAnnounced() {
    StarmapObject object = stored(_ -> {});

    admin.overrideVisibility(object.getId(), StarmapVisibilityOverride.HIDDEN, object.getVersion());
    admin.overrideVisibility(object.getId(), StarmapVisibilityOverride.HIDDEN, object.getVersion());

    assertThat(events.stream(TravelDataChangedEvent.class)).hasSize(1);
    assertThat(read(object).waypoint()).isFalse();
  }

  @Test
  @DisplayName("an admin's change to a place's link is announced")
  void aLinkChangeIsAnnounced() {
    StarmapObject star = stored(object -> object.setType("Star"));

    admin.changeLink(
        StarmapPlaceKind.STAR_SYSTEM,
        system.getId(),
        StarmapLinkAction.SET,
        star.getId(),
        null,
        false);

    assertThat(events.stream(TravelDataChangedEvent.class)).hasSize(1);
  }

  private TravelObjectFacts read(StarmapObject object) {
    return catalogue.read().objects().stream()
        .filter(facts -> facts.id().equals(object.getId()))
        .findAny()
        .orElseThrow();
  }

  private TravelTerminalFacts read(Terminal terminal) {
    return catalogue.read().terminals().stream()
        .filter(facts -> facts.terminalId().equals(terminal.getId()))
        .findAny()
        .orElseThrow();
  }

  private Orbit orbit(String name) {
    Orbit orbit = new Orbit();
    orbit.setName(name);
    orbit.setStarSystemName(SYSTEM);
    return orbits.save(orbit);
  }

  private SpaceStation station(String name, Orbit orbit) {
    SpaceStation station = new SpaceStation();
    station.setName(name);
    station.setStarSystemName(SYSTEM);
    station.setOrbitName(orbit.getName());
    return stations.save(station);
  }

  private Terminal terminal(String station, Orbit orbit) {
    Terminal terminal = new Terminal();
    terminal.setName("Travel-Terminal");
    terminal.setStarSystemName(SYSTEM);
    terminal.setOrbitName(orbit.getName());
    terminal.setSpaceStationName(station);
    return terminals.save(terminal);
  }

  private void distance(Orbit origin, Orbit destination, int gm) {
    OrbitDistance distance = new OrbitDistance();
    distance.setOriginStarSystem(system);
    distance.setOriginOrbit(origin);
    distance.setDestinationStarSystem(system);
    distance.setDestinationOrbit(destination);
    distance.setDistanceGm(gm);
    distances.save(distance);
  }

  private void link(String table, UUID row, StarmapObject object) {
    entityManager.flush();
    jdbc.update("UPDATE " + table + " SET starmap_object_id = ? WHERE id = ?", object.getId(), row);
  }

  private StarmapObject stored(Consumer<StarmapObject> changes) {
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName("TravelTest");
    object.setType("Manmade");
    object.setStarSystem(FOLDER);
    object.setPositionX(1.0);
    object.setPositionY(2.0);
    object.setPositionZ(3.0);
    object.setObstructionRadius(10.0);
    object.setIgnoredAsObstacle(false);
    object.setQuantumDestination(true);
    object.setHideInStarmap(false);
    changes.accept(object);
    return objects.saveAndFlush(object);
  }
}
