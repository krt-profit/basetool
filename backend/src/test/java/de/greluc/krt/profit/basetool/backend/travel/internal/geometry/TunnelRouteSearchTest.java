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

import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.connection;
import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.gate;
import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.Avoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.Detour;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;

/** The search between systems against every way there is, on random maps (REQ-TRADE-029). */
class TunnelRouteSearchTest {

  private static final double GM = 1e9;
  private static final int SYSTEMS = 6;
  private static final int WIDEST_GM = 200;
  private static final TravelTimes TIMES = new TravelTimes(10, 60);
  private static final List<QuantumDrive> CONVOY =
      List.of(TestDrives.TS_2, TestDrives.BEACON, TestDrives.HURACAN);

  @RepeatedTest(60)
  @DisplayName("a convoy takes the way its slowest ship flies fastest")
  void aConvoyTakesTheFastestWay(RepetitionInfo repetition) {
    RandomMap map = new RandomMap(new Random(repetition.getCurrentRepetition()));
    List<List<PathSection>> all = map.everyWay();
    TravelLeg leg = map.leg(TravelConditions.with(CONVOY));

    if (all.isEmpty()) {
      assertThat(leg).isInstanceOf(TravelLeg.Unknown.class);
    } else {
      assertThat(Objects.requireNonNull(((TravelLeg.Known) leg).seconds()))
          .isCloseTo(fastest(all), within(1e-6));
    }
  }

  @RepeatedTest(60)
  @DisplayName("without a ship the fewest tunnels win, then the shortest way")
  void withoutAShipTheFewestTunnelsWin(RepetitionInfo repetition) {
    RandomMap map = new RandomMap(new Random(repetition.getCurrentRepetition()));
    TravelLeg leg = map.leg(TravelConditions.WITHOUT_SHIP);

    Optional<List<PathSection>> best =
        map.everyWay().stream()
            .min(
                Comparator.comparingLong(TunnelRouteSearchTest::crossings)
                    .thenComparingDouble(TunnelRouteSearchTest::metres));

    if (best.isEmpty()) {
      assertThat(leg).isInstanceOf(TravelLeg.Unknown.class);
    } else {
      TravelLeg.Known known = (TravelLeg.Known) leg;
      assertThat(crossings(known.sections())).isEqualTo(crossings(best.get()));
      assertThat(known.metres()).isCloseTo(metres(best.get()), within(1e-3));
      assertThat(known.seconds()).isNull();
    }
  }

  @RepeatedTest(60)
  @DisplayName(
      "with closed tunnels the fastest open way is taken, and the detour says what it costs")
  void closedTunnelsAreNeverTaken(RepetitionInfo repetition) {
    Random random = new Random(repetition.getCurrentRepetition());
    RandomMap map = new RandomMap(random);
    Avoidances avoided = map.someAvoidances(random);
    List<List<PathSection>> all = map.everyWay();
    List<List<PathSection>> open = all.stream().filter(way -> isOpen(way, avoided)).toList();
    TravelLeg leg = map.leg(TravelConditions.with(CONVOY).withAvoided(avoided));

    if (all.isEmpty()) {
      assertThat(leg).isInstanceOf(TravelLeg.Unknown.class);
    } else if (open.isEmpty()) {
      assertThat(leg).isInstanceOf(TravelLeg.Unreachable.class);
    } else {
      TravelLeg.Known known = (TravelLeg.Known) leg;
      double extraSeconds = known.detour() == null ? 0 : extraSeconds(known.detour());
      assertThat(Objects.requireNonNull(known.seconds())).isCloseTo(fastest(open), within(1e-6));
      assertThat(isOpen(known.sections(), avoided)).isTrue();
      assertThat(extraSeconds).isCloseTo(fastest(open) - fastest(all), within(1e-6));
    }
  }

  private static double extraSeconds(Detour detour) {
    return Objects.requireNonNull(detour.extraSeconds());
  }

  private static double fastest(List<List<PathSection>> ways) {
    return ways.stream()
        .mapToDouble(way ->
            CONVOY.stream().mapToDouble(drive -> TIMES.seconds(way, drive)).max().orElseThrow())
        .min()
        .orElseThrow();
  }

  private static double metres(List<PathSection> way) {
    return way.stream().mapToDouble(PathSection::metres).sum();
  }

  private static long crossings(List<PathSection> way) {
    return way.stream().filter(PathSection.Crossing.class::isInstance).count();
  }

  private static boolean isOpen(List<PathSection> way, Avoidances avoided) {
    return way.stream()
        .filter(PathSection.Crossing.class::isInstance)
        .map(section -> ((PathSection.Crossing) section).connection())
        .noneMatch(connection ->
            avoided.connections().contains(connection)
                || avoided.starSystemIds().contains(connection.first().starSystemId())
                || avoided.starSystemIds().contains(connection.second().starSystemId()));
  }

  /** Systems on lines of their own with random tunnels between them. */
  private static final class RandomMap {

    private final TravelFactsBuilder facts = new TravelFactsBuilder();
    private final Map<String, Double> positions = new HashMap<>();
    private final List<List<Integer>> tunnels = new ArrayList<>();

    RandomMap(Random random) {
      place(random, 0, "start");
      place(random, SYSTEMS - 1, "end");
      for (int i = 0; i < SYSTEMS; i++) {
        for (int j = i + 1; j < SYSTEMS; j++) {
          if (random.nextInt(100) < 45) {
            tunnels.add(List.of(i, j));
            facts.tunnel(name(i), name(j));
            gateway(random, i, j);
            gateway(random, j, i);
          }
        }
      }
    }

    private void gateway(Random random, int system, int other) {
      String gate = gate(name(system), name(other));
      place(random, system, gate);
      facts.gateway(gate, gate);
    }

    private void place(Random random, int system, String name) {
      double x = random.nextInt(WIDEST_GM) * GM;
      facts.in(name(system)).station(name, x, 0);
      positions.put(name, x);
    }

    TravelLeg leg(TravelConditions conditions) {
      return StarmapGeometry.of(facts.build(), TIMES)
          .leg(
              new TravelPlace.MapObject(id("start")),
              new TravelPlace.MapObject(id("end")),
              conditions);
    }

    /** Avoids about every third tunnel and one of the systems between the ends. */
    Avoidances someAvoidances(Random random) {
      return new Avoidances(
          tunnels.stream()
              .filter(_ -> random.nextInt(3) == 0)
              .map(tunnel -> connection(name(tunnel.getFirst()), name(tunnel.getLast())))
              .collect(Collectors.toSet()),
          Set.of(id(name(random.nextInt(1, SYSTEMS - 1)))));
    }

    List<List<PathSection>> everyWay() {
      List<List<PathSection>> found = new ArrayList<>();
      walk(List.of(0), "start", List.of(), found);
      return found;
    }

    private void walk(
        List<Integer> visited, String here, List<PathSection> way, List<List<PathSection>> found) {
      int system = visited.getLast();
      if (system == SYSTEMS - 1) {
        found.add(with(way, jump(here, "end")));
        return;
      }
      for (List<Integer> tunnel : tunnels) {
        if (!tunnel.contains(system)) {
          continue;
        }
        int next = tunnel.getFirst() == system ? tunnel.getLast() : tunnel.getFirst();
        if (!visited.contains(next)) {
          List<Integer> further = new ArrayList<>(visited);
          further.add(next);
          walk(
              further,
              gate(name(next), name(system)),
              with(
                  with(way, jump(here, gate(name(system), name(next)))),
                  new PathSection.Crossing(TravelFactsBuilder.edge(name(system), name(next)))),
              found);
        }
      }
    }

    private PathSection jump(String from, String to) {
      return new PathSection.Jump(Math.abs(positions.get(from) - positions.get(to)));
    }

    private static List<PathSection> with(List<PathSection> way, PathSection next) {
      List<PathSection> longer = new ArrayList<>(way);
      longer.add(next);
      return longer;
    }

    private static String name(int system) {
      return "system " + system;
    }
  }
}
