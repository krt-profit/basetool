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
import static org.assertj.core.api.Assertions.assertThatCode;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GatewayFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OrbitDistanceFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.StarmapGeometry;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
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
  private static final String BEYOND = "Traveltest-Beyond";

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
  @Autowired private StarmapLinkChanger linkChanger;
  @Autowired private ApplicationEvents events;

  private StarSystem system;

  /** The gateway of the system with its orbit and the one behind its tunnel. */
  private Orbit gate;

  private Orbit beyondGate;

  @BeforeEach
  void setUp() {
    system = new StarSystem();
    system.setName(SYSTEM);
    system.setIsAvailableLive(true);
    starSystems.save(system);
    StarSystem beyond = new StarSystem();
    beyond.setName(BEYOND);
    beyond.setIsAvailableLive(true);
    starSystems.save(beyond);
    gate = orbit("Travel-Gate");
    beyondGate = orbit("Travel-Gate-Beyond", BEYOND);
    JumpPointEdge edge = new JumpPointEdge();
    edge.setOriginStarSystem(system);
    edge.setOriginOrbit(gate);
    edge.setDestinationStarSystem(beyond);
    edge.setDestinationOrbit(beyondGate);
    edges.saveAndFlush(edge);
  }

  @Test
  @DisplayName("a placed object carries its system, position and radii in metres")
  void aPlacedObjectCarriesItsGeometry() {
    StarmapObject moon =
        stored(object -> {
          object.setType("Moon");
          object.setObstructionRadius(275_000.0);
          object.setArrivalRadius(330_000.0);
          object.setBodyRadius(260_000.0);
        });

    assertThat(read(moon))
        .isEqualTo(
            new TravelObjectFacts(
                moon.getId(),
                null,
                TravelObjectKind.MOON,
                system.getId(),
                null,
                List.of(),
                List.of(),
                new StarmapPosition(1, 2, 3),
                275_000.0,
                330_000.0,
                260_000.0,
                true,
                true,
                null));
  }

  @Test
  @DisplayName("a jump point carries the largest ship its tunnel takes")
  void aJumpPointCarriesItsLargestShip() {
    assertThat(read(stored(object -> object.setLargestShipSize(JumpTunnelSize.XL))))
        .extracting(TravelObjectFacts::largestShipSize)
        .isEqualTo(JumpTunnelSize.XL);
  }

  @Test
  @DisplayName("the link of a gateway's orbit names its jump point before any other step")
  void aLinkedJumpPointCountsFirst() {
    StarmapObject linked = jumpPoint("Elsewhere", 0);
    jumpPoint("Traveltest - Traveltest-Beyond Jump Point", 0);
    link("orbit", gate.getId(), linked);

    assertThat(gateway()).isEqualTo(new GatewayFacts(gate.getId(), linked.getId(), List.of()));
  }

  @Test
  @DisplayName("a linked jump point of another star system does not count")
  void aLinkedJumpPointOfAnotherSystemDoesNotCount() {
    StarmapObject foreign = jumpPoint("Traveltest-Beyond - Traveltest Jump Point", 0);
    foreign.setStarSystem("traveltest beyond");
    StarmapObject named = jumpPoint("Traveltest - Traveltest-Beyond Jump Point", 0);
    link("orbit", gate.getId(), foreign);

    assertThat(gateway()).isEqualTo(new GatewayFacts(gate.getId(), named.getId(), List.of()));
  }

  @Test
  @DisplayName("a link to any other object counts as a station of the gateway")
  void anotherLinkedObjectCountsAsAStation() {
    StarmapObject linked = stored(_ -> {});
    StarmapObject station = gateStation(0);
    StarmapObject jumpPoint = jumpPoint("Unnamed", 0);
    link("orbit", gate.getId(), linked);

    assertThat(gateway())
        .isEqualTo(
            new GatewayFacts(
                gate.getId(), jumpPoint.getId(), List.of(linked.getId(), station.getId())));
  }

  @Test
  @DisplayName("without a link the game name tells the jump point, wherever another one lies")
  void theGameNameTellsTheJumpPoint() {
    StarmapObject station = gateStation(0);
    StarmapObject named = jumpPoint("Traveltest - Traveltest-Beyond Jump Point", 1e9);
    jumpPoint("Traveltest-Traveltest-Beyond Jump Point Wreck Site", 0);

    assertThat(gateway())
        .isEqualTo(new GatewayFacts(gate.getId(), named.getId(), List.of(station.getId())));
  }

  @Test
  @DisplayName("without a name the one jump point beside the gateway station counts")
  void theJumpPointBesideTheStationCounts() {
    gateStation(0);
    StarmapObject near = jumpPoint("Traveltest - Magnus Jump Point", 200_000);
    jumpPoint("Traveltest - Terra Jump Point", 200_001);

    assertThat(gateway().jumpPointId()).isEqualTo(near.getId());
  }

  @Test
  @DisplayName("jump points that fit equally well, are gone or lie elsewhere are none")
  void anAmbiguousJumpPointIsNone() {
    assertThat(gateway().jumpPointId()).isNull();
    gateStation(0);
    assertThat(gateway().jumpPointId()).isNull();
    jumpPoint("Traveltest - Traveltest-Beyond Jump Point", 0).setP4kDeletedAt(Instant.now());
    jumpPoint("Gone", 0).setStarSystem("nowhere");
    assertThat(gateway().jumpPointId()).isNull();
    jumpPoint("One", 0);
    assertThat(gateway().jumpPointId()).isNotNull();
    jumpPoint("Two", 0);
    assertThat(gateway().jumpPointId()).isNull();
    jumpPoint("Traveltest - Traveltest-Beyond Jump Point", 0);
    assertThat(gateway().jumpPointId()).isNotNull();
    jumpPoint("Traveltest-Traveltest-Beyond Jump Point", 0);
    assertThat(gateway().jumpPointId()).isNull();
  }

  @Test
  @DisplayName("a gate too small closes the tunnel, and the way ends at the visible station")
  void aStoredTunnelSizeClosesTheTunnel() {
    StarmapObject start = stored(_ -> {});
    StarmapObject station = gateStation(100);
    jumpPoint("Traveltest - Traveltest-Beyond Jump Point", 0).setLargestShipSize(JumpTunnelSize.M);
    StarmapObject arrival =
        stored(object -> {
          object.setStarSystem("traveltest beyond");
          object.setPositionX(500.0);
        });
    StarmapObject destination = stored(object -> object.setStarSystem("traveltest beyond"));
    link("space_station", station("Travel-Arrival", beyondGate).getId(), arrival);
    StarmapGeometry geometry = StarmapGeometry.of(catalogue.read(), new TravelTimes(10, 300));
    TravelPlace from = new TravelPlace.MapObject(start.getId());
    TravelPlace to = new TravelPlace.MapObject(destination.getId());

    assertThat(
            geometry.leg(from, to, TravelConditions.WITHOUT_SHIP.withLargestShip(LandingPadSize.M)))
        .isInstanceOfSatisfying(
            TravelLeg.Known.class,
            leg ->
                assertThat(leg.path())
                    .containsExactly(
                        new PathPoint.MapObject(start.getId()),
                        new PathPoint.MapObject(station.getId()),
                        new PathPoint.MapObject(arrival.getId()),
                        new PathPoint.MapObject(destination.getId())));
    assertThat(
            geometry.leg(from, to, TravelConditions.WITHOUT_SHIP.withLargestShip(LandingPadSize.L)))
        .isInstanceOfSatisfying(
            TravelLeg.Unreachable.class,
            leg -> assertThat(leg.reasons()).containsExactly(ClosureReason.SHIP_SIZE));
  }

  @Test
  @DisplayName("a stored tunnel that puts a gateway into another system stops no measurement")
  void aWrongStoredSystemStopsNoMeasurement() {
    StarSystem elsewhere = new StarSystem();
    elsewhere.setName("Traveltest Elsewhere");
    starSystems.save(elsewhere);
    JumpPointEdge back = new JumpPointEdge();
    back.setOriginStarSystem(elsewhere);
    back.setOriginOrbit(beyondGate);
    back.setDestinationStarSystem(system);
    back.setDestinationOrbit(gate);
    edges.saveAndFlush(back);

    TravelCatalogueFacts facts = catalogue.read();

    assertThat(facts.gateways())
        .extracting(GatewayFacts::orbitId)
        .containsExactlyInAnyOrder(gate.getId(), beyondGate.getId());
    assertThatCode(() -> StarmapGeometry.of(facts, new TravelTimes(10, 300)))
        .doesNotThrowAnyException();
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
    assertThat(read(station).surroundingObjectIds()).containsExactly(planet.getId());
    assertThat(read(desk).surroundingObjectIds()).containsExactly(planet.getId());
    assertThat(read(desk).enclosingObjectIds()).containsExactly(station.getId());
    assertThat(read(station).enclosingObjectIds()).isEmpty();
    assertThat(read(desk).orbitId()).isEqualTo(orbit.getId());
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
  @DisplayName("what lies around an object is what all its places name, its terminals coming last")
  void theSurroundingsAreWhatThePlacesAgreeOn() {
    StarmapObject shared = stored(_ -> {});
    StarmapObject planet = stored(object -> object.setType("Planet"));
    Orbit near = orbit("Travel-Orbit-1");
    Orbit far = orbit("Travel-Orbit-2");
    link("orbit", near.getId(), planet);
    link("orbit", far.getId(), stored(object -> object.setType("Planet")));
    link("space_station", station("One", near).getId(), shared);
    link("terminal", terminal("Elsewhere", far).getId(), shared);

    assertThat(read(shared).surroundingObjectIds()).containsExactly(planet.getId());
    assertThat(read(shared).orbitId()).isEqualTo(near.getId());

    link("space_station", station("Two", far).getId(), shared);

    assertThat(read(shared).surroundingObjectIds()).isEmpty();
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

    linkChanger.change(
        new StarmapLinkChange(
            StarmapPlaceKind.STAR_SYSTEM,
            system.getId(),
            StarmapLinkAction.SET,
            new SeenStarmapObject(star.getId(), star.getP4kUuid()),
            null,
            false,
            null,
            false));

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

  private GatewayFacts gateway() {
    return catalogue.read().gateways().stream()
        .filter(facts -> facts.orbitId().equals(gate.getId()))
        .findAny()
        .orElseThrow();
  }

  /** Stores a jump point as the game has it, on the x axis and hidden on the starmap. */
  private StarmapObject jumpPoint(String name, double x) {
    return stored(object -> {
      object.setType("JumpPoint");
      object.setName(name);
      object.setHideInStarmap(true);
      object.setPositionX(x);
      object.setObstructionRadius(null);
    });
  }

  private StarmapObject gateStation(double x) {
    StarmapObject station =
        stored(object -> {
          object.setPositionX(x);
          object.setObstructionRadius(null);
        });
    link("space_station", station("Travel-Gate-Station", gate).getId(), station);
    return station;
  }

  private Orbit orbit(String name) {
    return orbit(name, SYSTEM);
  }

  private Orbit orbit(String name, String starSystem) {
    Orbit orbit = new Orbit();
    orbit.setName(name);
    orbit.setStarSystemName(starSystem);
    return orbits.save(orbit);
  }

  private SpaceStation station(String name, Orbit orbit) {
    SpaceStation station = new SpaceStation();
    station.setName(name);
    station.setStarSystemName(orbit.getStarSystemName());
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
