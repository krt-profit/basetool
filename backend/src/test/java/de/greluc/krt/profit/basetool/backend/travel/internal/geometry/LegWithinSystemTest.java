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

package de.greluc.krt.profit.basetool.backend.travel.internal.geometry;

import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.util.List;
import java.util.Objects;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The distance and time of a leg inside one star system (REQ-TRADE-010, REQ-TRADE-011). */
class LegWithinSystemTest {

  private static final double GM = 1e9;
  private static final double ALIGNMENT_SECONDS = 10;
  private static final Offset<Double> MILLIMETRE = within(1e-3);
  private static final StarmapPosition MOON = new StarmapPosition(5_000, 0, 0);
  private static final TravelConditions WITH_TS_2 = TravelConditions.with(List.of(TestDrives.TS_2));

  @Test
  @DisplayName("a leg is the straight line between two positions")
  void aLegIsTheStraightLine() {
    TravelFactsBuilder map = new TravelFactsBuilder().station("a", 0, 0).station("b", 3, 4);

    TravelLeg.Known leg = known(map, object("a"), object("b"));

    assertThat(leg.path()).containsExactly(point("a"), point("b"));
    assertThat(leg.sections()).containsExactly(new PathSection.Jump(5));
    assertThat(leg.metres()).isEqualTo(5);
    assertThat(leg.straightMetres()).isEqualTo(5);
    assertThat(leg.seconds()).isNull();
    assertThat(leg.estimates()).isEmpty();
  }

  @Test
  @DisplayName("a terminal lies at the nearest of its places that has a position")
  void aTerminalTakesTheNearestPosition() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .unplaced("shop", null)
            .station("station", 10, 0)
            .planet("planet", 99, null)
            .station("b", 0, 0)
            .terminal("admin", null, List.of("shop", "station"), List.of("planet"));

    TravelLeg.Known leg = known(map, terminal("admin"), object("b"));

    assertThat(leg.path()).containsExactly(point("station"), point("b"));
    assertThat(leg.metres()).isEqualTo(10);
    assertThat(leg.estimates()).isEmpty();
  }

  @Test
  @DisplayName("a way to a body ends at its surface, the straight line as well")
  void aWayToABodyEndsAtItsSurface() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .planet("near", 0, 5.0)
            .surface("near", 4)
            .planet("far", 200, 5.0)
            .surface("far", 3)
            .planet("between", 100, 10.0)
            .station("beside", 100, 100);

    TravelLeg.Known leg = known(map, object("near"), object("far"));

    assertThat(leg.path()).containsExactly(point("near"), point("beside"), point("far"));
    assertThat(leg.metres()).isCloseTo(2 * Math.hypot(100, 100) - 7, within(1e-9));
    assertThat(leg.straightMetres()).isEqualTo(193);
    assertThat(leg.estimates()).isEmpty();
    assertThat(known(map, object("between"), object("beside")).estimates())
        .containsExactly(TravelEstimate.BODY_CENTRE);
  }

  @Test
  @DisplayName("the moon around a place without a position stands in for it, estimated")
  void theMoonStandsInForAnUnplacedOutpost() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .unplaced("outpost", null, "moon", "planet")
            .moon("moon", new StarmapPosition(10, 0, 0), null, null)
            .planet("planet", 99, null)
            .station("b", 0, 0)
            .terminal("linked", null, List.of("outpost"), List.of("moon", "planet"))
            .terminal("unlinked", null, List.of(), List.of("moon", "planet"));

    TravelLeg.Known linked = known(map, terminal("linked"), object("b"));
    TravelLeg.Known unlinked = known(map, object("b"), terminal("unlinked"));
    TravelLeg.Known chosen = known(map, object("outpost"), object("b"));

    assertThat(chosen).isEqualTo(linked);
    assertThat(linked.path()).containsExactly(point("outpost"), point("b"));
    assertThat(unlinked.path())
        .containsExactly(point("b"), new PathPoint.UnlinkedTerminal(id("unlinked")));
    for (TravelLeg.Known leg : List.of(linked, unlinked)) {
      assertThat(leg.metres()).isEqualTo(10);
      assertThat(leg.estimates()).containsExactly(TravelEstimate.SURROUNDING_POSITION);
    }
    assertThat(TravelEstimate.SURROUNDING_POSITION.isOfDistance()).isTrue();
  }

  @Test
  @DisplayName("two places known only by one moon take their orbits, never a distance of nothing")
  void twoPlacesOfOneMoonAreNotTheSamePlace() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .moon("moon", MOON, null, null)
            .terminal("a", "orbit", List.of(), List.of("moon"))
            .terminal("b", "orbit", List.of(), List.of("moon"))
            .terminal("c", null, List.of(), List.of("moon"));

    TravelLeg.Known leg = (TravelLeg.Known) leg(map, terminal("a"), terminal("b"), WITH_TS_2);

    assertThat(leg.path())
        .containsExactly(
            new PathPoint.UnlinkedTerminal(id("a")), new PathPoint.UnlinkedTerminal(id("b")));
    assertThat(leg.seconds()).isEqualTo(TestDrives.TS_2.spoolUpSeconds() + ALIGNMENT_SECONDS);
    assertThat(leg.straightMetres()).isNull();
    assertThat(leg.estimates()).containsExactly(TravelEstimate.ORBIT_DISTANCE);
    for (TravelPlace other : List.of(terminal("c"), object("moon"))) {
      assertThat(leg(map, terminal("a"), other, WITH_TS_2))
          .isInstanceOfSatisfying(
              TravelLeg.Unknown.class,
              unknown -> assertThat(unknown.gap()).isEqualTo(TravelGap.NO_DISTANCE));
    }
  }

  @Test
  @DisplayName("a leg between terminals equals the leg between their places")
  void terminalsMeasureLikeTheirPlaces() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .station("a", 0, 0)
            .station("b", 7 * GM, 0)
            .moon("moon", MOON, null, null)
            .unplaced("c", "oc", "moon")
            .unplaced("d", "od", "moon")
            .unplacedIn("e", "oe", List.of("b"), List.of("moon"))
            .terminal("ta", "oa", "a")
            .terminal("tb", "ob", "b")
            .terminal("tc", "oc", List.of("c"), List.of("moon"))
            .terminal("td", "od", List.of("d"), List.of("moon"))
            .terminal("te", "oe", List.of("e", "b"), List.of("moon"))
            .orbitDistance("oa", "ob", 99)
            .orbitDistance("oc", "od", 2);

    for (List<String> ends :
        List.of(
            List.of("a", "b"),
            List.of("a", "c"),
            List.of("c", "d"),
            List.of("a", "e"),
            List.of("e", "b"))) {
      TravelPlace from = object(ends.getFirst());
      TravelPlace to = object(ends.getLast());
      assertThat(
              leg(map, terminal("t" + ends.getFirst()), terminal("t" + ends.getLast()), WITH_TS_2))
          .isInstanceOf(TravelLeg.Known.class)
          .isEqualTo(leg(map, from, to, WITH_TS_2));
    }
  }

  @Test
  @DisplayName("the placed station around an unplaced object is its place before the planet")
  void anUnplacedObjectLiesInItsStation() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .station("station", 10, 0)
            .station("b", 0, 0)
            .planet("planet", 99, null)
            .unplacedIn("shop", null, List.of("station"), List.of("planet"));

    TravelLeg.Known leg = known(map, object("shop"), object("b"));

    assertThat(leg.path()).containsExactly(point("station"), point("b"));
    assertThat(leg.metres()).isEqualTo(10);
    assertThat(leg.estimates()).isEmpty();
    TravelLeg.Known hidden = known(map.hide("station"), object("shop"), object("b"));
    assertThat(hidden.path()).containsExactly(point("shop"), point("b"));
    assertThat(hidden.metres()).isEqualTo(10);
  }

  @Test
  @DisplayName("without a position the orbit distance of that direction stands in, estimated")
  void theOrbitDistanceStandsIn() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .station("a", 0, 0)
            .terminal("placed", "oa", "a")
            .terminal("lost", "ob")
            .orbitDistance("oa", "ob", 12)
            .orbitDistance("ob", "oa", 13);

    TravelLeg.Known there = known(map, terminal("placed"), terminal("lost"));
    TravelLeg.Known back = known(map, terminal("lost"), terminal("placed"));

    assertThat(there.path())
        .containsExactly(point("a"), new PathPoint.UnlinkedTerminal(id("lost")));
    assertThat(there.metres()).isEqualTo(12 * GM);
    assertThat(there.straightMetres()).isNull();
    assertThat(there.estimates()).containsExactly(TravelEstimate.ORBIT_DISTANCE);
    assertThat(TravelEstimate.ORBIT_DISTANCE.isOfDistance()).isTrue();
    assertThat(back.metres()).isEqualTo(13 * GM);
  }

  @Test
  @DisplayName("within one orbit the distance is zero and only the jump's overhead stays")
  void withinOneOrbitOnlyTheOverheadStays() {
    TravelFactsBuilder map = new TravelFactsBuilder().terminal("a", "orbit").terminal("b", "orbit");

    TravelLeg.Known leg = (TravelLeg.Known) leg(map, terminal("a"), terminal("b"), WITH_TS_2);

    assertThat(leg.metres()).isZero();
    assertThat(leg.seconds()).isEqualTo(TestDrives.TS_2.spoolUpSeconds() + ALIGNMENT_SECONDS);
    assertThat(leg.estimates()).containsExactly(TravelEstimate.ORBIT_DISTANCE);
  }

  @Test
  @DisplayName("an unplaced starmap object takes the distance of its own orbit")
  void anUnplacedObjectTakesItsOrbit() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .unplaced("delamar", "od")
            .terminal("t", "ot")
            .orbitDistance("od", "ot", 4);

    TravelLeg.Known leg = known(map, object("delamar"), terminal("t"));

    assertThat(leg.metres()).isEqualTo(4 * GM);
    assertThat(leg.path().getFirst()).isEqualTo(point("delamar"));
  }

  @Test
  @DisplayName("with neither a position nor an orbit distance the leg stays unknown")
  void withoutEitherSourceTheLegIsUnknown() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .station("a", 0, 0)
            .terminal("placed", "oa", "a")
            .terminal("lost", "ob")
            .terminal("adrift", null);

    assertThat(leg(map, terminal("placed"), terminal("lost"), TravelConditions.WITHOUT_SHIP))
        .isEqualTo(
            new TravelLeg.Unknown(
                point("a"), new PathPoint.UnlinkedTerminal(id("lost")), TravelGap.NO_DISTANCE));
    assertThat(leg(map, terminal("adrift"), terminal("lost"), TravelConditions.WITHOUT_SHIP))
        .isInstanceOf(TravelLeg.Unknown.class);
    assertThat(leg(map, object("nowhere"), object("a"), TravelConditions.WITHOUT_SHIP))
        .isInstanceOf(TravelLeg.Unknown.class);
  }

  @Test
  @DisplayName("two terminals of one place are joined by nothing")
  void onePlaceNeedsNoJump() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .station("a", 0, 0)
            .terminal("t1", null, "a")
            .terminal("t2", null, "a");

    TravelLeg.Known leg = (TravelLeg.Known) leg(map, terminal("t1"), terminal("t2"), WITH_TS_2);

    assertThat(leg.path()).containsExactly(point("a"));
    assertThat(leg.metres()).isZero();
    assertThat(leg.seconds()).isZero();
  }

  @Test
  @DisplayName("a terminal at a hidden place keeps the position and never names the object")
  void aTerminalNeverNamesAHiddenPlace() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .station("hidden", 10, 0)
            .hide("hidden")
            .station("b", 0, 0)
            .moon("moon", MOON, null, null)
            .unplaced("lost", null, "moon")
            .hide("lost")
            .terminal("desk", null, List.of("hidden"), List.of("moon"))
            .terminal("lost desk", null, List.of("lost"), List.of("moon"))
            .terminal("adrift", null, "lost");
    PathPoint gap = new PathPoint.UnlinkedTerminal(id("desk"));

    TravelLeg.Known there = known(map, object("b"), terminal("desk"));

    assertThat(there.path()).containsExactly(point("b"), gap);
    assertThat(there.metres()).isEqualTo(10);
    assertThat(there.estimates()).isEmpty();
    assertThat(known(map, terminal("desk"), object("b")).path()).containsExactly(gap, point("b"));
    assertThat(known(map, object("b"), terminal("lost desk")).path())
        .containsExactly(point("b"), new PathPoint.UnlinkedTerminal(id("lost desk")));
    assertThat(leg(map, terminal("adrift"), terminal("desk"), TravelConditions.WITHOUT_SHIP))
        .isEqualTo(
            new TravelLeg.Unknown(
                new PathPoint.UnlinkedTerminal(id("adrift")), gap, TravelGap.NO_DISTANCE));
  }

  @Test
  @DisplayName("two terminals of one hidden place are one place too")
  void oneHiddenPlaceNeedsNoJump() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .station("hidden", 0, 0)
            .hide("hidden")
            .moon("moon", MOON, null, null)
            .hide("moon")
            .terminal("t1", null, "hidden")
            .terminal("t2", null, "hidden")
            .terminal("on moon", null, "moon")
            .terminal("near moon", null, List.of(), List.of("moon"));

    TravelLeg.Known leg = (TravelLeg.Known) leg(map, terminal("t1"), terminal("t2"), WITH_TS_2);

    assertThat(leg.path()).containsExactly(new PathPoint.UnlinkedTerminal(id("t1")));
    assertThat(leg.metres()).isZero();
    assertThat(leg.seconds()).isZero();
    assertThat(leg(map, terminal("on moon"), terminal("near moon"), WITH_TS_2))
        .isInstanceOf(TravelLeg.Unknown.class);
  }

  @Test
  @DisplayName("two outposts on opposite sides of a moon are half its circumference apart")
  void oppositeOutpostsAreHalfTheCircumferenceApart() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .moon("moon", MOON, 110.0, 105.0)
            .outpost("east", "moon", new StarmapPosition(5_100, 0, 0))
            .outpost("west", "moon", new StarmapPosition(4_900, 0, 0));

    TravelLeg.Known leg = known(map, object("east"), object("west"));

    assertThat(leg.metres()).isCloseTo(Math.PI * 100, MILLIMETRE);
    assertThat(leg.sections()).hasOnlyElementsOfType(PathSection.Arc.class);
    assertThat(leg.straightMetres()).isEqualTo(200);
    assertThat(leg.estimates()).containsExactly(TravelEstimate.SURFACE_ARC);
    assertThat(TravelEstimate.SURFACE_ARC.isOfDistance()).isFalse();
  }

  @Test
  @DisplayName("the arc's radius is the mean distance of both ends from the centre")
  void theArcTakesTheMeanRadius() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .moon("moon", MOON, 110.0, null)
            .outpost("east", null, new StarmapPosition(5_100, 0, 0))
            .outpost("north", null, new StarmapPosition(5_000, 0, 104));

    assertThat(known(map, object("east"), object("north")).metres())
        .isCloseTo(Math.PI / 2 * 102, MILLIMETRE);
  }

  @Test
  @DisplayName("the body a place lies at decides, not the one the starmap tree names")
  void theNearestBodyDecides() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .moon("moon", MOON, 110.0, null)
            .moon("other", new StarmapPosition(90_000, 0, 0), 110.0, null)
            .outpost("east", "other", new StarmapPosition(5_100, 0, 0))
            .outpost("west", "moon", new StarmapPosition(4_900, 0, 0));

    assertThat(known(map, object("east"), object("west")).sections())
        .hasOnlyElementsOfType(PathSection.Arc.class);
  }

  @Test
  @DisplayName("without an arrival radius the obstruction radius tells the surface")
  void theObstructionRadiusStandsInForTheArrivalRadius() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .moon("moon", MOON, null, 105.0)
            .outpost("east", null, new StarmapPosition(5_100, 0, 0))
            .outpost("west", null, new StarmapPosition(4_900, 0, 0));

    assertThat(known(map, object("east"), object("west")).sections())
        .hasOnlyElementsOfType(PathSection.Arc.class);
  }

  @Test
  @DisplayName("a station, a place inside one and a place above the reach stand on no surface")
  void onlyGroundPlacesStandOnASurface() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .moon("moon", MOON, 110.0, null)
            .outpost("east", null, new StarmapPosition(5_100, 0, 0))
            .station("station", 4_900, 0)
            .outpost("clinic", "station", new StarmapPosition(4_900, 0, 0))
            .outpost("high", null, new StarmapPosition(4_889, 0, 0));

    for (String other : List.of("station", "clinic", "high")) {
      assertThat(known(map, object("east"), object(other)).sections())
          .as(other)
          .hasOnlyElementsOfType(PathSection.Jump.class);
    }
  }

  @Test
  @DisplayName("a leg takes as long as its slowest ship needs")
  void theSlowestShipDecides() {
    TravelFactsBuilder map = new TravelFactsBuilder().station("a", 0, 0).station("b", 120 * GM, 0);

    TravelLeg.Known leg =
        (TravelLeg.Known)
            leg(
                map,
                object("a"),
                object("b"),
                TravelConditions.with(List.of(TestDrives.TS_2, TestDrives.BEACON)));

    assertThat(Objects.requireNonNull(leg.seconds()))
        .isCloseTo(755.1 + 4.4 + ALIGNMENT_SECONDS, within(0.06));
  }

  private static TravelLeg.Known known(TravelFactsBuilder map, TravelPlace from, TravelPlace to) {
    return (TravelLeg.Known) leg(map, from, to, TravelConditions.WITHOUT_SHIP);
  }

  private static TravelLeg leg(
      TravelFactsBuilder map, TravelPlace from, TravelPlace to, TravelConditions conditions) {
    return StarmapGeometry.of(map.build(), new TravelTimes(ALIGNMENT_SECONDS, 300))
        .leg(from, to, conditions);
  }

  private static TravelPlace object(String name) {
    return new TravelPlace.MapObject(id(name));
  }

  private static TravelPlace terminal(String name) {
    return new TravelPlace.Terminal(id(name));
  }

  private static PathPoint point(String name) {
    return new PathPoint.MapObject(id(name));
  }
}
