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
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Test;

/** How a leg passes the bodies in its way (REQ-TRADE-012, REQ-TRADE-187). */
class DetourTest {

  private static final TravelTimes TIMES = new TravelTimes(10, 300);

  @Test
  @DisplayName("a leg through a planet takes the waypoint with the shortest way")
  void aLegThroughAPlanetTakesAWaypoint() {
    TravelFactsBuilder map =
        ends(new TravelFactsBuilder().planet("planet", 0, 10.0))
            .station("near", 0, 30)
            .station("far", 0, -40);

    TravelLeg.Known leg = known(map);

    assertThat(leg.path()).containsExactly(point("a"), point("near"), point("b"));
    assertThat(leg.sections())
        .containsExactly(
            new PathSection.Jump(Math.sqrt(10_900)), new PathSection.Jump(Math.sqrt(10_900)));
    assertThat(leg.metres()).isCloseTo(2 * Math.sqrt(10_900), within(1e-9));
    assertThat(leg.straightMetres()).isEqualTo(200);
    assertThat(leg.estimates()).isEmpty();
  }

  @Test
  @DisplayName("each jump of a detour has its own flight and overhead")
  void eachJumpOfADetourIsTimed() {
    TravelFactsBuilder map =
        ends(new TravelFactsBuilder().planet("planet", 0, 10.0)).station("near", 0, 30);

    TravelLeg.Known leg = known(map, TravelConditions.with(List.of(TestDrives.TS_2)));

    assertThat(leg.seconds()).isEqualTo(TIMES.seconds(leg.sections(), TestDrives.TS_2));
    assertThat(Objects.requireNonNull(leg.seconds())).isGreaterThan(6.3 + 13.9 + 2 * 10);
  }

  @Test
  @DisplayName("a leg past a body without a radius goes straight")
  void aBodyWithoutARadiusIsNoObstacle() {
    TravelFactsBuilder map =
        ends(new TravelFactsBuilder().planet("planet", 0, null)).station("near", 0, 30);

    assertThat(known(map).path()).containsExactly(point("a"), point("b"));
  }

  @Test
  @DisplayName("a detour goes over several waypoints when one is not enough")
  void aDetourMayNeedSeveralWaypoints() {
    TravelFactsBuilder map =
        ends(new TravelFactsBuilder().planet("planet", 0, 50.0))
            .station("left", -60, 60)
            .station("right", 60, 60);

    assertThat(known(map).path())
        .containsExactly(point("a"), point("left"), point("right"), point("b"));
  }

  @Test
  @DisplayName("a waypoint inside an obstruction is of no use")
  void aWaypointInsideAnObstructionIsOfNoUse() {
    TravelFactsBuilder map =
        ends(new TravelFactsBuilder().planet("planet", 0, 10.0)).station("low", 0, 9);

    assertThat(leg(map, TravelConditions.WITHOUT_SHIP))
        .isEqualTo(new TravelLeg.Unknown(point("a"), point("b"), TravelGap.NO_PATH));
  }

  @Test
  @DisplayName("a surface stop's own body does not obstruct its legs, another one does")
  void theOwnBodyDoesNotObstruct() {
    TravelFactsBuilder map =
        new TravelFactsBuilder()
            .moon("moon", new StarmapPosition(0, 0, 0), 12.0, 10.0)
            .outpost("a", "moon", new StarmapPosition(-11, 0, 0))
            .station("b", 100, 0)
            .station("near", 0, 30);

    assertThat(known(map).path()).containsExactly(point("a"), point("b"));
    assertThat(known(map.planet("planet", 50, 10.0)).path())
        .containsExactly(point("a"), point("near"), point("b"));
  }

  @Test
  @DisplayName("a sphere an end lies in does not obstruct its leg")
  void theSphereAroundAnEndDoesNotObstruct() {
    TravelFactsBuilder map =
        new TravelFactsBuilder().planet("planet", 0, 10.0).station("a", -5, 0).station("b", 100, 0);

    assertThat(known(map).path()).containsExactly(point("a"), point("b"));
  }

  @RepeatedTest(40)
  @DisplayName("on a random map the way is as short as the best of all ways")
  void theWayIsTheShortestOfAll(RepetitionInfo repetition) {
    Random random = new Random(repetition.getCurrentRepetition());
    TravelFactsBuilder map = ends(new TravelFactsBuilder());
    List<StarmapPosition> places = new ArrayList<>();
    places.add(new StarmapPosition(-100, 0, 0));
    places.add(new StarmapPosition(100, 0, 0));
    for (int i = 0; i < 12; i++) {
      StarmapPosition place =
          new StarmapPosition(random.nextInt(-90, 90), random.nextInt(-90, 90), 0);
      places.add(place);
      map.station("w" + i, place.x(), place.y());
    }
    List<Sphere> spheres = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      double x = random.nextInt(-60, 60);
      double radius = random.nextInt(5, 35);
      spheres.add(new Sphere(id("p" + i), new StarmapPosition(x, 0, 0), radius));
      map.planet("p" + i, x, radius);
    }

    double shortest = shortestOfAll(places, spheres);

    if (Double.isInfinite(shortest)) {
      assertThat(leg(map, TravelConditions.WITHOUT_SHIP)).isInstanceOf(TravelLeg.Unknown.class);
    } else {
      assertThat(known(map).metres()).isCloseTo(shortest, within(1e-6));
    }
  }

  /** Relaxes every pair of places over every third one; the ends are the first two. */
  private static double shortestOfAll(List<StarmapPosition> places, List<Sphere> spheres) {
    int count = places.size();
    double[][] metres = new double[count][count];
    for (int i = 0; i < count; i++) {
      for (int j = 0; j < count; j++) {
        StarmapPosition from = places.get(i);
        StarmapPosition to = places.get(j);
        metres[i][j] =
            spheres.stream().anyMatch(sphere -> sphere.blocks(from, to))
                ? Double.POSITIVE_INFINITY
                : from.distanceTo(to);
      }
    }
    for (int over = 0; over < count; over++) {
      for (int i = 0; i < count; i++) {
        for (int j = 0; j < count; j++) {
          metres[i][j] = Math.min(metres[i][j], metres[i][over] + metres[over][j]);
        }
      }
    }
    return metres[0][1];
  }

  /** Adds the ends of the leg, 100 m to either side of the origin. */
  private static TravelFactsBuilder ends(TravelFactsBuilder map) {
    return map.station("a", -100, 0).station("b", 100, 0);
  }

  private static TravelLeg.Known known(TravelFactsBuilder map) {
    return known(map, TravelConditions.WITHOUT_SHIP);
  }

  private static TravelLeg.Known known(TravelFactsBuilder map, TravelConditions conditions) {
    return (TravelLeg.Known) leg(map, conditions);
  }

  private static TravelLeg leg(TravelFactsBuilder map, TravelConditions conditions) {
    return StarmapGeometry.of(map.build(), TIMES)
        .leg(new TravelPlace.MapObject(id("a")), new TravelPlace.MapObject(id("b")), conditions);
  }

  private static PathPoint point(String name) {
    return new PathPoint.MapObject(id(name));
  }
}
