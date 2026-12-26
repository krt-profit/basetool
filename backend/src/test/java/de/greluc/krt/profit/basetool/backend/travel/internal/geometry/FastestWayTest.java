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
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Test;

/** Which of the ways past the bodies a leg takes: the fastest, or the shortest without a ship. */
class FastestWayTest {

  private static final TravelTimes TIMES = new TravelTimes(10, 300);
  private static final List<QuantumDrive> CONVOY =
      List.of(TestDrives.TS_2, TestDrives.BEACON, TestDrives.HURACAN);

  @Test
  @DisplayName("around Crusader one jump more costs more time than the shorter way saves")
  void aShipSavesAJump() {
    TravelLeg.Known shortest = known(crusader(), TravelConditions.WITHOUT_SHIP);
    TravelLeg.Known fastest = known(crusader(), TravelConditions.with(List.of(TestDrives.BEACON)));

    assertThat(shortest.path())
        .containsExactly(point("a"), point("seraphim"), point("comm003"), point("b"));
    assertThat(shortest.metres()).isCloseTo(171_033_534, within(1.0));
    assertThat(TIMES.seconds(shortest.sections(), TestDrives.BEACON))
        .isCloseTo(72.27, within(0.005));
    assertThat(fastest.path()).containsExactly(point("a"), point("comm004"), point("b"));
    assertThat(fastest.metres()).isCloseTo(173_354_797, within(1.0));
    assertThat(fastest.seconds()).isCloseTo(47.71, within(0.005));
  }

  @RepeatedTest(60)
  @DisplayName("on a random map no way is faster, for one ship and for a convoy")
  void noWayIsFaster(RepetitionInfo repetition) {
    RandomSpace space = new RandomSpace(new Random(repetition.getCurrentRepetition()));

    for (List<QuantumDrive> ships : List.of(List.of(TestDrives.BEACON), CONVOY)) {
      TravelConditions conditions = TravelConditions.with(ships);
      ToDoubleFunction<List<PathSection>> slowest =
          way -> ships.stream().mapToDouble(drive -> TIMES.seconds(way, drive)).max().orElseThrow();
      if (space.ways().isEmpty()) {
        assertThat(space.leg(conditions)).isInstanceOf(TravelLeg.Unknown.class);
      } else {
        TravelLeg.Known leg = (TravelLeg.Known) space.leg(conditions);
        assertThat(Objects.requireNonNull(leg.seconds()))
            .isCloseTo(space.least(slowest), within(1e-6));
      }
    }
  }

  @RepeatedTest(60)
  @DisplayName("on a random map no way is shorter without a ship")
  void noWayIsShorter(RepetitionInfo repetition) {
    RandomSpace space = new RandomSpace(new Random(repetition.getCurrentRepetition()));
    TravelLeg leg = space.leg(TravelConditions.WITHOUT_SHIP);

    if (space.ways().isEmpty()) {
      assertThat(leg).isInstanceOf(TravelLeg.Unknown.class);
    } else {
      double shortest = space.least(way -> way.stream().mapToDouble(PathSection::metres).sum());
      assertThat(((TravelLeg.Known) leg).metres()).isCloseTo(shortest, within(1e-3));
    }
  }

  /** The surroundings of Crusader in the game files of 4.10.0, from Security Post Awala on. */
  private static TravelFactsBuilder crusader() {
    return new TravelFactsBuilder()
        .planet("planet", new StarmapPosition(-18_962_176_000.0, -2_664_960_000.0, 0), 7_540_000.0)
        .moon(
            "cellin",
            new StarmapPosition(-18_987_611_119.233, -2_709_009_660.705, 0),
            423_349.7,
            264_000.0)
        .outpost(
            "a", "cellin", new StarmapPosition(-18_987_369_411.587, -2_708_976_705.024, 92_301.232))
        .station("b", new StarmapPosition(-18_963_563_916.92, -2_656_157_796.235, 24_000))
        .station(
            "seraphim", new StarmapPosition(-18_956_299_901.798, -2_666_344_206.723, 5_565_883.232))
        .station("comm003", new StarmapPosition(-18_930_975_156.799, -2_610_305_761.306, 24_000))
        .station("comm004", new StarmapPosition(-19_022_766_463.269, -2_614_450_580.45, 24_000));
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

  /** Two ends, a few waypoints and bodies anywhere in space, with every way between the ends. */
  private static final class RandomSpace {

    private static final int WAYPOINTS = 5;
    private static final int BODIES = 6;
    private static final int WIDEST = 100;

    private final TravelFactsBuilder map = new TravelFactsBuilder();
    private final List<StarmapPosition> places = new ArrayList<>();
    private final List<Sphere> bodies = new ArrayList<>();

    /** The bodies neither end lies in, which alone obstruct the leg. */
    private final List<Sphere> obstacles;

    private final List<List<PathSection>> ways = new ArrayList<>();
    private final Random random;

    /** How many metres one unit of the map stands for: from moons apart to systems wide. */
    private final double scale;

    RandomSpace(Random random) {
      this.random = random;
      this.scale = Math.pow(10, 5 + random.nextInt(5));
      station("a");
      station("b");
      for (int i = 0; i < WAYPOINTS; i++) {
        station("waypoint " + i);
      }
      for (int i = 0; i < BODIES; i++) {
        StarmapPosition centre = anywhere(WIDEST / 2);
        double radius = (10 + random.nextInt(40)) * scale;
        bodies.add(new Sphere(id("body " + i), centre, radius));
        map.planet("body " + i, centre, radius);
      }
      obstacles =
          bodies.stream()
              .filter(body -> !isInside(places.get(0), body) && !isInside(places.get(1), body))
              .toList();
      walk(List.of(0), List.of());
    }

    private void station(String name) {
      StarmapPosition place = anywhere(WIDEST);
      places.add(place);
      map.station(name, place);
    }

    private StarmapPosition anywhere(int widest) {
      return new StarmapPosition(
          random.nextInt(-widest, widest) * scale,
          random.nextInt(-widest, widest) * scale,
          random.nextInt(-widest, widest) * scale);
    }

    TravelLeg leg(TravelConditions conditions) {
      return FastestWayTest.leg(map, conditions);
    }

    List<List<PathSection>> ways() {
      return ways;
    }

    double least(ToDoubleFunction<List<PathSection>> cost) {
      return ways.stream().mapToDouble(cost).min().orElseThrow();
    }

    private void walk(List<Integer> visited, List<PathSection> way) {
      StarmapPosition here = places.get(visited.getLast());
      for (int next = 1; next < places.size(); next++) {
        StarmapPosition there = places.get(next);
        boolean isUseless =
            visited.contains(next)
                || (next > 1 && bodies.stream().anyMatch(body -> isInside(there, body)))
                || obstacles.stream().anyMatch(body -> crosses(here, there, body));
        if (isUseless) {
          continue;
        }
        List<PathSection> longer = new ArrayList<>(way);
        longer.add(new PathSection.Jump(length(here, there)));
        if (next == 1) {
          ways.add(longer);
        } else {
          List<Integer> further = new ArrayList<>(visited);
          further.add(next);
          walk(further, longer);
        }
      }
    }

    private static boolean isInside(StarmapPosition place, Sphere body) {
      return length(place, body.centre()) < body.radius();
    }

    /** Measures the height of the centre above the line by the area of the triangle they form. */
    private static boolean crosses(StarmapPosition from, StarmapPosition to, Sphere body) {
      double base = length(from, to);
      double left = length(from, body.centre());
      double right = length(to, body.centre());
      if (left * left + base * base <= right * right) {
        return left < body.radius();
      }
      if (right * right + base * base <= left * left) {
        return right < body.radius();
      }
      double half = (base + left + right) / 2;
      double area = Math.sqrt(Math.max(0, half * (half - base) * (half - left) * (half - right)));
      return 2 * area / base < body.radius();
    }

    private static double length(StarmapPosition a, StarmapPosition b) {
      return Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z());
    }
  }
}
