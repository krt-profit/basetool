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

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.JumpPace;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Searches the way between two star systems (REQ-TRADE-029): the one the slowest ship flies
 * fastest, or without a ship the one with the fewest tunnels, then the shortest.
 *
 * <p>A uniform-cost search over the gateways. The ships fly at different speeds, so no single cost
 * decides which partial way to a gateway is the better one; every way no other one beats in all
 * respects is followed.
 */
final class TunnelRoute {

  private final SystemGraph graph;
  private final LegEnds ends;
  private final SystemWays ways;
  private final TravelTimes times;
  private final List<QuantumDrive> drives;
  private final List<JumpPace> paces;
  private final Closures closures;

  /** The ways inside a system the search has already computed. */
  private final Map<Stretch, WaySearch> stretches = new HashMap<>();

  private final PriorityQueue<Partial> open = new PriorityQueue<>(Partial.BEST_FIRST);

  /** The ways followed so far by the gateway they arrive at. */
  private final Map<PathPoint, List<Partial>> followed = new HashMap<>();

  /** Why the first way inside a system could not be computed, or {@code null}. */
  private @Nullable WaySearch.Blocked gap;

  /**
   * Prepares a search.
   *
   * @param graph the tunnels
   * @param ends knows the gateways
   * @param ways finds the ways inside a system
   * @param times times a way
   * @param drives the drive of each ship, or none
   * @param closures what must not be taken
   */
  TunnelRoute(
      @NotNull SystemGraph graph,
      @NotNull LegEnds ends,
      @NotNull SystemWays ways,
      @NotNull TravelTimes times,
      @NotNull List<QuantumDrive> drives,
      @NotNull Closures closures) {
    this.graph = graph;
    this.ends = ends;
    this.ways = ways;
    this.times = times;
    this.drives = drives;
    this.paces = drives.stream().map(times::paceOf).toList();
    this.closures = closures;
  }

  /**
   * Finds the way. A way with an unknown part is taken for none while another one is known.
   *
   * @param from where it starts
   * @param to where it leads, in another star system
   * @return the way, or what is missing for one
   */
  @NotNull
  WaySearch between(@NotNull LegEnd from, @NotNull LegEnd to) {
    follow(new Partial(from, LegPath.at(from.point()), List.of(), 0, false), from, to);
    for (Partial best = open.poll(); best != null; best = open.poll()) {
      if (best.end().equals(to)) {
        return WaySearch.Found.of(best.way());
      }
      if (isBeaten(best)) {
        continue;
      }
      followed.computeIfAbsent(best.end().point(), _ -> new ArrayList<>()).add(best);
      follow(best, from, to);
    }
    return gap == null ? new WaySearch.Blocked(TravelGap.NO_TUNNEL) : gap;
  }

  /** Continues a way to the destination or, outside its system, through every open tunnel. */
  private void follow(@NotNull Partial partial, @NotNull LegEnd from, @NotNull LegEnd to) {
    UUID system = partial.end().starSystemId();
    if (to.starSystemId() != null && to.starSystemId().equals(system)) {
      for (LegPath rest : stretch(partial.end(), to)) {
        open.add(partial(to, partial.way().then(rest), partial.crossings()));
      }
      return;
    }
    for (JumpEdge edge : graph.edges()) {
      if (!edge.from().starSystemId().equals(system)
          || edge.to().starSystemId().equals(from.starSystemId())
          || !closures.isOpen(edge)) {
        continue;
      }
      JumpConnection connection = JumpConnection.of(edge);
      LegEnd arrival = ends.ofGateway(edge.to(), connection);
      LegEnd departure = ends.ofGateway(edge.from(), connection);
      LegPath tunnel =
          LegPath.direct(departure, arrival, new PathSection.Crossing(connection), Set.of());
      for (LegPath toGateway : stretch(partial.end(), departure)) {
        open.add(
            partial(arrival, partial.way().then(toGateway).then(tunnel), partial.crossings() + 1));
      }
    }
  }

  /** Finds the ways between two places of a system, none when a part of them is unknown. */
  @NotNull
  private List<LegPath> stretch(@NotNull LegEnd from, @NotNull LegEnd to) {
    WaySearch found =
        stretches.computeIfAbsent(
            new Stretch(from.point(), to.point()),
            _ -> ways.between(from, to, paces, closures::isOpenWaypoint));
    return switch (found) {
      case WaySearch.Found(List<LegPath> known) -> known;
      case WaySearch.Blocked blocked -> {
        if (gap == null) {
          gap = blocked;
        }
        yield List.of();
      }
    };
  }

  @NotNull
  private Partial partial(@NotNull LegEnd end, @NotNull LegPath way, int crossings) {
    return new Partial(
        end,
        way,
        drives.stream().map(drive -> times.seconds(way.sections(), drive)).toList(),
        crossings,
        way.sections().stream().anyMatch(section -> !(section instanceof PathSection.Crossing)));
  }

  private boolean isBeaten(@NotNull Partial partial) {
    return followed.getOrDefault(partial.end().point(), List.of()).stream()
        .anyMatch(other -> other.isNowhereWorseThan(partial));
  }

  /**
   * The two ends of a way inside a system.
   *
   * @param from where it starts
   * @param to where it leads
   */
  private record Stretch(@NotNull PathPoint from, @NotNull PathPoint to) {}

  /**
   * A way from the start to a gateway or to the destination.
   *
   * @param end where it has arrived
   * @param way the way
   * @param seconds each ship's time in seconds
   * @param crossings the tunnels it takes
   * @param jumped whether it holds a quantum jump, after which every further one costs a cooldown
   */
  private record Partial(
      @NotNull LegEnd end,
      @NotNull LegPath way,
      @NotNull List<Double> seconds,
      int crossings,
      boolean jumped) {

    static final Comparator<Partial> BEST_FIRST =
        Comparator.comparingDouble(Partial::slowestSeconds)
            .thenComparingInt(Partial::crossings)
            .thenComparingDouble(Partial::metres);

    double slowestSeconds() {
      return seconds.stream().mapToDouble(Double::doubleValue).max().orElse(0);
    }

    double metres() {
      return way.metres();
    }

    boolean isNowhereWorseThan(@NotNull Partial other) {
      if (crossings > other.crossings || metres() > other.metres() || (jumped && !other.jumped)) {
        return false;
      }
      for (int ship = 0; ship < seconds.size(); ship++) {
        if (seconds.get(ship) > other.seconds.get(ship)) {
          return false;
        }
      }
      return true;
    }
  }
}
