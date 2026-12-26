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

package de.greluc.krt.profit.basetool.backend.starmap.internal.measure;

import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.gate;
import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectKind;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.starmap.internal.ShownObjects;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapProperties;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasuredStepDto.Kind;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasurementRequest.MeasuringShip;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.AvoidedConnection;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.RouteAvoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometrySource;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.StarmapGeometry;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** Measuring over a chain of points (REQ-MAP-001…007). */
class MeasurementServiceTest {

  private static final double MM = 1_000_000;

  /** The objects of the geometry the map does not show. */
  private final Set<UUID> hidden = new HashSet<>(Set.of(id("hidden station"), id("hidden sun")));

  private static final MeasuringShip SHIP = new MeasuringShip(null, id("ship"), null);

  /**
   * West and east lie 20 Mm apart with a planet of 1 Mm between them; north lies 5 Mm beside it.
   * Three systems form a triangle, so an avoided connection leaves a way through the third.
   */
  private final StarmapGeometry geometry =
      StarmapGeometry.of(
          new TravelFactsBuilder()
              .planet("planet", 0, MM)
              .station("west", -10 * MM, 0)
              .station("east", 10 * MM, 0)
              .station("north", 0, 5 * MM)
              .station("hidden station", 0, 900 * MM)
              .object(kind("hidden sun", TravelObjectKind.STAR))
              .unplaced("lost", null)
              .unplaced("orbiting", "far orbit")
              .unplaced("circling", "near orbit")
              .unplaced("outpost", null, "moon")
              .unplaced("depot", "moon orbit", "moon")
              .unplaced("clinic", "moon orbit", "moon")
              .unplaced("drifter", "far orbit")
              .unplacedIn("shop", null, List.of("east"), List.of("moon"))
              .terminal("shop desk", null, List.of("shop", "east"), List.of("moon"))
              .terminal("west desk", null, "west")
              .terminal("outpost desk", null, List.of("outpost"), List.of("moon"))
              .orbitDistance("near orbit", "far orbit", 3)
              .moon("rock", new StarmapPosition(0, 0, 500 * MM), 0.4 * MM, 0.3 * MM)
              .surface("rock", 0.25 * MM)
              .station("orbiter", new StarmapPosition(0, 0, 501 * MM))
              .station("mine", new StarmapPosition(0, 0, 500.1 * MM))
              .moon("pebble", new StarmapPosition(-20 * MM, 0, 0), 0.4 * MM, 0.3 * MM)
              .surface("pebble", MM)
              .station("distant", new StarmapPosition(0, 0, 700 * MM))
              .outpost("hut", null, new StarmapPosition(0, 0, 500.25 * MM))
              .object(unplacedOutpost("tent", "rock"))
              .object(kind("sun", TravelObjectKind.STAR))
              .object(kind("moon", TravelObjectKind.MOON))
              .object(kind("system", TravelObjectKind.STAR_SYSTEM))
              .tunnel("stanton", "pyro")
              .tunnel("stanton", "nyx")
              .tunnel("nyx", "pyro")
              .gateway(gate("stanton", "pyro"), "s-p")
              .gateway(gate("stanton", "nyx"), "s-n")
              .jumpPoint("s-p", 40 * MM, null)
              .jumpPoint("s-n", 50 * MM, null)
              .in("pyro")
              .station("ruin", 0, 0)
              .terminal("ruin desk", null, "ruin")
              .gateway(gate("pyro", "stanton"), "p-s")
              .gateway(gate("pyro", "nyx"), "p-n")
              .jumpPoint("p-s", 30 * MM, JumpTunnelSize.M)
              .jumpPoint("p-n", 60 * MM, null)
              .in("nyx")
              .gateway(gate("nyx", "stanton"), "n-s")
              .gateway(gate("nyx", "pyro"), "n-p")
              .jumpPoint("n-s", 0, null)
              .jumpPoint("n-p", 70 * MM, null)
              .build(),
          new TravelTimes(10, 300));

  private final ShownObjects shownObjects = mock(ShownObjects.class);
  private final TravelGeometrySource geometries = mock(TravelGeometrySource.class);
  private final MeasuringShips ships = mock(MeasuringShips.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final MeasurementService service = service(10);

  @Test
  @DisplayName("each section and the total show")
  void aChainIsMeasuredBySection() {
    MeasurementResponse answer = measure("west", "north", "east");

    assertThat(answer.sections())
        .extracting(MeasuredSectionDto::metres)
        .allSatisfy(metres -> assertThat(metres).isCloseTo(11.18034 * MM, within(10.0)));
    assertThat(answer.metres()).isCloseTo(22.36068 * MM, within(10.0));
    assertThat(answer.seconds()).isNull();
    assertThat(answer.drive()).isNull();
  }

  @Test
  @DisplayName("a section past a planet shows the path over its waypoint and the straight line")
  void aSectionPastAPlanetShowsBoth() {
    MeasuredSectionDto section = measure("west", "east").sections().getFirst();

    assertThat(section.status()).isEqualTo(MeasuredSectionStatus.KNOWN);
    assertThat(section.path())
        .extracting(MeasuredPathPointDto::starmapObjectId)
        .containsExactly(id("west"), id("north"), id("east"));
    assertThat(section.steps()).extracting(MeasuredStepDto::kind).containsOnly(Kind.JUMP);
    assertThat(section.metres()).isCloseTo(22.36068 * MM, within(10.0));
    assertThat(section.straightMetres()).isEqualTo(20 * MM);
  }

  @Test
  @DisplayName("a free section is its own straight line and shows none beside it")
  void aFreeSectionShowsNoStraightLine() {
    assertThat(measure("west", "north").sections().getFirst().straightMetres()).isNull();
    assertThat(measure("west", "west").sections().getFirst())
        .satisfies(section -> {
          assertThat(section.metres()).isZero();
          assertThat(section.straightMetres()).isNull();
        });
  }

  @Test
  @DisplayName("a section between two systems names its gateways in order and no straight line")
  void aSectionAcrossSystemsNamesItsGateways() {
    MeasuredSectionDto there = measure("east", "ruin").sections().getFirst();
    MeasuredSectionDto back = measure("ruin", "east").sections().getFirst();

    assertThat(there.straightMetres()).isNull();
    assertThat(there.steps())
        .containsExactly(
            new MeasuredStepDto(Kind.JUMP, 30 * MM, null, null),
            new MeasuredStepDto(Kind.TUNNEL, 0, gate("stanton", "pyro"), gate("pyro", "stanton")),
            new MeasuredStepDto(Kind.JUMP, 30 * MM, null, null));
    assertThat(back.steps().get(1))
        .isEqualTo(
            new MeasuredStepDto(Kind.TUNNEL, 0, gate("pyro", "stanton"), gate("stanton", "pyro")));
  }

  @Test
  @DisplayName("an unknown section keeps the others' values and makes the total unknown")
  void anUnknownSectionMakesTheTotalUnknown() {
    fliesWith(known(Set.of()), null);

    MeasurementResponse answer =
        service.measure(new MeasurementRequest(ids("west", "north", "lost"), SHIP, null));

    assertThat(answer.sections().getFirst().metres()).isNotNull();
    assertThat(answer.sections().getFirst().seconds()).isNotNull();
    assertThat(answer.sections().getLast())
        .satisfies(section -> {
          assertThat(section.status()).isEqualTo(MeasuredSectionStatus.UNKNOWN);
          assertThat(section.gap()).isEqualTo(TravelGap.NO_DISTANCE);
          assertThat(section.metres()).isNull();
        });
    assertThat(answer.metres()).isNull();
    assertThat(answer.seconds()).isNull();
    assertThat(count("unknown")).isOne();
  }

  @Test
  @DisplayName("an orbit distance is an estimate")
  void anOrbitDistanceIsAnEstimate() {
    MeasurementResponse answer = measure("circling", "orbiting");

    assertThat(answer.metres()).isEqualTo(3_000 * MM);
    assertThat(answer.distanceEstimated()).isTrue();
    assertThat(answer.timeEstimated()).isFalse();
    assertThat(answer.sections().getFirst().estimates())
        .containsExactly(TravelEstimate.ORBIT_DISTANCE);
    assertThat(count("estimated")).isOne();
  }

  @Test
  @DisplayName("ten points are measured, more than the settings allow are refused")
  void morePointsThanTheSettingsAllowAreRefused() {
    assertThat(measure(Collections.nCopies(10, "west").toArray(String[]::new)).sections())
        .hasSize(9);
    MeasurementRequest four =
        new MeasurementRequest(ids("west", "north", "east", "west"), null, null);
    assertThatThrownBy(() -> service(3).measure(four))
        .isInstanceOf(BadRequestException.class)
        .hasMessage("error.starmap.measure.points.tooMany");
  }

  @ParameterizedTest
  @CsvSource({
    "system, starSystem",
    "nowhere, unknown",
    "hidden station, unknown",
    "hidden sun, unknown"
  })
  @DisplayName("a star system, an unknown and a hidden object are no measuring points")
  void onlyPlacesAreMeasuringPoints(String point, String reason) {
    assertRefused("error.starmap.measure.points." + reason, "west", point);
    assertThat(measured()).isZero();
  }

  @Test
  @DisplayName("a station in orbit measures its height over the surface, without a time")
  void aStationInOrbitMeasuresItsHeight() {
    fliesWith(known(Set.of()), null);

    MeasurementResponse answer =
        service.measure(new MeasurementRequest(ids("orbiter", "rock", "distant"), SHIP, null));

    MeasuredSectionDto height = answer.sections().getFirst();
    assertThat(height.metres()).isEqualTo(0.75 * MM);
    assertThat(height.seconds()).isNull();
    assertThat(height.untimed()).isEqualTo(UntimedReason.HEIGHT);
    assertThat(height.estimates()).isEmpty();
    MeasuredSectionDto away = answer.sections().getLast();
    assertThat(away.metres()).isEqualTo(199.75 * MM);
    assertThat(away.seconds()).isPositive();
    assertThat(away.untimed()).isNull();
    assertThat(count("complete")).isOne();
  }

  @Test
  @DisplayName("a height has no time the other way round either, and is never below zero")
  void aHeightIsOneBothWays() {
    fliesWith(known(Set.of()), null);

    List<MeasuredSectionDto> sections =
        service
            .measure(new MeasurementRequest(ids("rock", "orbiter", "rock", "mine"), SHIP, null))
            .sections();

    assertThat(sections).extracting(MeasuredSectionDto::untimed).containsOnly(UntimedReason.HEIGHT);
    assertThat(sections)
        .extracting(MeasuredSectionDto::metres)
        .containsExactly(0.75 * MM, 0.75 * MM, 0.0);
  }

  @Test
  @DisplayName("the straight line from a body begins at its surface as well")
  void aStraightLineBeginsAtTheSurface() {
    assertThat(measure("pebble", "east").sections().getFirst().straightMetres()).isEqualTo(29 * MM);
  }

  @ParameterizedTest
  @CsvSource({"hut, rock", "rock, hut", "tent, rock"})
  @DisplayName("a place on the surface is not measured to its own body, placed or not")
  void aSurfacePlaceIsNotMeasuredToItsBody(String from, String to) {
    assertRefused("error.starmap.measure.points.ownBody", from, to);
    assertThat(measure(from, "west").sections()).hasSize(1);
  }

  @Test
  @DisplayName("a star gives a distance and never a time")
  void aStarGivesADistanceOnly() {
    fliesWith(known(Set.of()), null);

    MeasuredSectionDto section =
        service
            .measure(new MeasurementRequest(ids("west", "sun"), SHIP, null))
            .sections()
            .getFirst();

    assertThat(section.metres()).isPositive();
    assertThat(section.seconds()).isNull();
    assertThat(section.untimed()).isEqualTo(UntimedReason.STAR);
    assertThat(section.estimates()).containsExactly(TravelEstimate.BODY_CENTRE);
  }

  @ParameterizedTest
  @CsvSource({"west, planet", "planet, west"})
  @DisplayName("a body without a known radius is measured to its centre, estimated")
  void aBodyWithoutARadiusIsMeasuredToItsCentre(String from, String to) {
    MeasurementResponse answer = measure(from, to);

    assertThat(answer.metres()).isEqualTo(10 * MM);
    assertThat(answer.distanceEstimated()).isTrue();
    assertThat(answer.sections().getFirst().estimates())
        .containsExactly(TravelEstimate.BODY_CENTRE);
  }

  @Test
  @DisplayName("a refused ship answers alike for a hidden and an unknown point")
  void aRefusedShipTellsNothingOfAHiddenPoint() {
    BadRequestException refusal = new BadRequestException("error.starmap.measure.ship.notOffered");
    when(ships.resolve(any())).thenThrow(refusal);

    for (String point : List.of("hidden station", "nowhere")) {
      MeasurementRequest request = new MeasurementRequest(ids("west", point), SHIP, null);
      assertThatThrownBy(() -> service.measure(request)).isSameAs(refusal);
    }
  }

  @Test
  @DisplayName("a waypoint hidden since the geometry was built is not named, its way stays")
  void aWaypointHiddenSinceIsNotNamed() {
    hidden.add(id("north"));

    MeasuredSectionDto section = measure("west", "east").sections().getFirst();

    assertThat(section.path())
        .extracting(MeasuredPathPointDto::starmapObjectId)
        .containsExactly(id("west"), null, id("east"));
    assertThat(section.metres()).isCloseTo(22.36068 * MM, within(10.0));
    verify(shownObjects).among(anySet());
  }

  @ParameterizedTest
  @CsvSource({"west, ruin", "outpost, ruin", "outpost, west", "shop, west"})
  @DisplayName("a section equals the trade-route leg between terminals at the same places")
  void aSectionIsTheTradeRouteLegOfItsPlaces(String from, String to) {
    fliesWith(known(Set.of()), LandingPadSize.S);

    MeasurementResponse answer = service.measure(new MeasurementRequest(ids(from, to), SHIP, null));

    TravelLeg leg =
        geometry.leg(
            new TravelPlace.Terminal(id(from + " desk")),
            new TravelPlace.Terminal(id(to + " desk")),
            TravelConditions.with(List.of(TestDrives.BEACON)));
    assertThat(answer.sections()).containsExactly(MeasuredSectionDto.of(leg, null, objectsOf(leg)));
    assertThat(leg)
        .isInstanceOfSatisfying(
            TravelLeg.Known.class,
            known -> {
              assertThat(answer.seconds()).isEqualTo(known.seconds());
              assertThat(answer.metres()).isEqualTo(known.metres());
            });
    assertThat(answer.drive())
        .isEqualTo(new MeasuredDriveDto(id("beacon"), DriveSource.FACTORY, Set.of()));
  }

  @Test
  @DisplayName("a section equals the trade-route leg with the same avoidances too")
  void anAvoidingSectionIsTheTradeRouteLeg() {
    fliesWith(known(Set.of()), null);
    AvoidedConnection avoided =
        new AvoidedConnection(id(gate("pyro", "stanton")), id(gate("stanton", "pyro")));
    RouteAvoidances avoidances = new RouteAvoidances(Set.of(avoided), Set.of());

    MeasurementResponse answer =
        service.measure(new MeasurementRequest(ids("west", "ruin"), SHIP, avoidances));

    TravelLeg leg =
        geometry.leg(
            new TravelPlace.Terminal(id("west desk")),
            new TravelPlace.Terminal(id("ruin desk")),
            TravelConditions.with(List.of(TestDrives.BEACON))
                .withAvoided(avoidances.in(geometry.systemGraph())));
    assertThat(answer.sections()).containsExactly(MeasuredSectionDto.of(leg, null, objectsOf(leg)));
    assertThat(answer.sections().getFirst().detour()).isNotNull();
  }

  @Test
  @DisplayName("the body around an unplaced point stands in for it, estimated")
  void theBodyAroundAPointStandsIn() {
    MeasurementResponse answer = measure("outpost", "west");

    assertThat(answer.distanceEstimated()).isTrue();
    assertThat(answer.sections().getFirst().estimates())
        .containsExactly(TravelEstimate.SURROUNDING_POSITION);
  }

  @ParameterizedTest
  @CsvSource({"depot, clinic", "clinic, depot", "orbiting, drifter", "depot, moon"})
  @DisplayName("points told apart by nothing are unknown, never zero metres apart")
  void anUnknownDistanceIsNeverZero(String from, String to) {
    fliesWith(known(Set.of()), null);

    MeasurementResponse answer = service.measure(new MeasurementRequest(ids(from, to), SHIP, null));

    assertThat(answer.sections().getFirst())
        .satisfies(section -> {
          assertThat(section.status()).isEqualTo(MeasuredSectionStatus.UNKNOWN);
          assertThat(section.gap()).isEqualTo(TravelGap.NO_DISTANCE);
          assertThat(section.metres()).isNull();
          assertThat(section.seconds()).isNull();
        });
    assertThat(answer.metres()).isNull();
    assertThat(answer.seconds()).isNull();
    assertThat(count("unknown")).isOne();
  }

  @Test
  @DisplayName("a drive with stand-in values makes the time an estimate, not the distance")
  void aStandInDriveEstimatesTheTimeAlone() {
    fliesWith(known(Set.of(DriveEstimate.SUBSTITUTE_VALUES)), null);

    MeasurementResponse answer =
        service.measure(new MeasurementRequest(ids("west", "north"), SHIP, null));

    assertThat(answer.timeEstimated()).isTrue();
    assertThat(answer.distanceEstimated()).isFalse();
    assertThat(count("estimated")).isOne();
  }

  @Test
  @DisplayName("a ship whose drive nothing tells has a distance and no time")
  void anUnknownDriveLeavesTheDistance() {
    fliesWith(null, null);

    MeasurementResponse answer =
        service.measure(new MeasurementRequest(ids("west", "north"), SHIP, null));

    assertThat(answer.metres()).isNotNull();
    assertThat(answer.seconds()).isNull();
    assertThat(answer.drive()).isNull();
    assertThat(count("unknown")).isOne();
  }

  @Test
  @DisplayName("only the lists of a request bring a detour with its extra time")
  void anAvoidedConnectionShowsItsDetour() {
    fliesWith(known(Set.of()), null);
    AvoidedConnection avoided =
        new AvoidedConnection(id(gate("pyro", "stanton")), id(gate("stanton", "pyro")));

    MeasuredSectionDto open = eastToRuin(null);
    MeasuredSectionDto detoured = eastToRuin(new RouteAvoidances(Set.of(avoided), Set.of()));

    assertThat(open.detour()).isNull();
    assertThat(detoured.detour()).isNotNull();
    assertThat(detoured.detour().closed())
        .singleElement()
        .extracting(MeasuredDetourDto.LeftOut::reason)
        .isEqualTo(ClosureReason.AVOIDED_CONNECTION);
    assertThat(detoured.detour().extraSeconds())
        .isEqualTo(detoured.seconds() - open.seconds())
        .isPositive();
  }

  @Test
  @DisplayName("a detour to a star tells how much farther it is, not how much longer")
  void aDetourWithoutATimeKeepsItsDistance() {
    fliesWith(known(Set.of()), null);
    AvoidedConnection avoided =
        new AvoidedConnection(id(gate("pyro", "stanton")), id(gate("stanton", "pyro")));

    MeasuredDetourDto detour =
        service
            .measure(
                new MeasurementRequest(
                    ids("ruin", "sun"), SHIP, new RouteAvoidances(Set.of(avoided), Set.of())))
            .sections()
            .getFirst()
            .detour();

    assertThat(detour).isNotNull();
    assertThat(detour.extraSeconds()).isNull();
    assertThat(detour.extraMetres()).isNotZero();
  }

  @Test
  @DisplayName("a point in an avoided system is unreachable, never unknown")
  void anAvoidedSystemIsUnreachable() {
    MeasurementResponse answer =
        service.measure(
            new MeasurementRequest(
                ids("lost", "west", "ruin"),
                null,
                new RouteAvoidances(Set.of(), Set.of(id("pyro")))));

    assertThat(answer.sections().getLast())
        .satisfies(section -> {
          assertThat(section.status()).isEqualTo(MeasuredSectionStatus.UNREACHABLE);
          assertThat(section.closures()).containsExactly(ClosureReason.AVOIDED_SYSTEM);
          assertThat(section.gap()).isNull();
        });
    assertThat(count("unreachable")).isOne();
  }

  @Test
  @DisplayName("a tunnel too small for the ship is left out")
  void aTunnelTooSmallIsClosed() {
    fliesWith(known(Set.of()), LandingPadSize.L);

    assertThat(eastToRuin(null).detour().closed())
        .extracting(MeasuredDetourDto.LeftOut::reason)
        .containsExactly(ClosureReason.SHIP_SIZE);
  }

  @Test
  @DisplayName("a calculation that breaks off is counted as failed and passed on")
  void aFailureIsCounted() {
    IllegalStateException broken = new IllegalStateException("broken");
    when(geometries.current()).thenThrow(broken);

    assertThatThrownBy(() -> measure("west", "east")).isSameAs(broken);
    assertThat(count("failed")).isOne();
  }

  @ParameterizedTest
  @EnumSource
  @DisplayName("every outcome has its series before the first measurement")
  void everySeriesStartsAtZero(MeasurementOutcome outcome) {
    assertThat(count(outcome.label())).isZero();
  }

  private MeasurementService service(int maxPoints) {
    when(geometries.current()).thenReturn(geometry);
    when(shownObjects.among(anySet()))
        .thenAnswer(call ->
            call.<Set<UUID>>getArgument(0).stream()
                .filter(point -> !hidden.contains(point))
                .collect(Collectors.toSet()));
    return new MeasurementService(
        shownObjects,
        geometries,
        ships,
        new StarmapProperties(
            new StarmapProperties.Grouping(100_000),
            new StarmapProperties.Measure(maxPoints, 60),
            new StarmapProperties.Shops(30),
            new StarmapProperties.Filter(120)),
        new MeasurementMetrics(meters));
  }

  private MeasuredSectionDto eastToRuin(RouteAvoidances avoided) {
    return service
        .measure(new MeasurementRequest(ids("east", "ruin"), SHIP, avoided))
        .sections()
        .getFirst();
  }

  private MeasurementResponse measure(String... points) {
    return service.measure(new MeasurementRequest(ids(points), null, null));
  }

  private void assertRefused(String message, String... points) {
    assertThatThrownBy(() -> measure(points))
        .isInstanceOf(BadRequestException.class)
        .hasMessage(message);
  }

  private void fliesWith(ShipDrive.Known drive, LandingPadSize size) {
    when(ships.resolve(any())).thenReturn(new MeasuringShips.Resolved(drive, size));
  }

  private double count(String outcome) {
    return meters.get("basetool.starmap.measurements").tag("outcome", outcome).counter().count();
  }

  private long measured() {
    return meters.get("basetool.starmap.measurement.duration").timer().count();
  }

  private static ShipDrive.Known known(Set<DriveEstimate> estimates) {
    return new ShipDrive.Known(
        TestDrives.BEACON, id("beacon"), DriveSource.FACTORY, false, estimates, null);
  }

  private static Set<UUID> objectsOf(TravelLeg leg) {
    return ((TravelLeg.Known) leg)
        .path().stream()
            .map(PathPoint.MapObject.class::cast)
            .map(PathPoint.MapObject::starmapObjectId)
            .collect(Collectors.toSet());
  }

  private static List<UUID> ids(String... names) {
    return Arrays.stream(names).map(TravelFactsBuilder::id).toList();
  }

  private static TravelObjectFacts unplacedOutpost(String name, String around) {
    return new TravelObjectFacts(
        id(name),
        null,
        TravelObjectKind.GROUND_PLACE,
        TravelFactsBuilder.STANTON,
        null,
        List.of(),
        List.of(id(around)),
        null,
        null,
        null,
        null,
        true,
        false,
        null);
  }

  private static TravelObjectFacts kind(String name, TravelObjectKind kind) {
    return new TravelObjectFacts(
        id(name),
        null,
        kind,
        TravelFactsBuilder.STANTON,
        null,
        List.of(),
        List.of(),
        new StarmapPosition(0, 0, 900 * MM),
        null,
        null,
        null,
        true,
        false,
        null);
  }
}
