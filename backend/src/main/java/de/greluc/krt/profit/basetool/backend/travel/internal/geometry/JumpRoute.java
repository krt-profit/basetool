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

import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Searches the shortest way of jumps between two places of one star system whose lines cross no
 * obstruction sphere (REQ-TRADE-012): A* over the waypoints, the straight line to the destination
 * as the estimate. Of two equally long ways the one with fewer jumps is taken.
 *
 * <p>A sphere one of the ends lies in, and the body an end stands on, obstruct none of the jumps:
 * leaving and reaching it belongs to the stop.
 */
final class JumpRoute {

  /** The index of the start in {@link #places}; the waypoints follow, the destination is last. */
  private static final int START = 0;

  private final List<Sphere> obstacles;
  private final List<Waypoint> waypoints;
  private final List<StarmapPosition> places;
  private final int destination;

  /** The shortest known way to each place in metres. */
  private final double[] metres;

  private final int[] jumps;
  private final int[] previous;
  private final boolean[] settled;

  private JumpRoute(
      @NotNull List<Sphere> obstacles,
      @NotNull List<Waypoint> waypoints,
      @NotNull StarmapPosition from,
      @NotNull StarmapPosition to) {
    this.obstacles = obstacles;
    this.waypoints = waypoints;
    this.places = new ArrayList<>();
    places.add(from);
    waypoints.forEach(waypoint -> places.add(waypoint.position()));
    places.add(to);
    this.destination = places.size() - 1;
    this.metres = new double[places.size()];
    this.jumps = new int[places.size()];
    this.previous = new int[places.size()];
    this.settled = new boolean[places.size()];
    Arrays.fill(metres, Double.POSITIVE_INFINITY);
    metres[START] = 0;
  }

  /**
   * Finds the waypoints a leg goes over.
   *
   * @param space the star system
   * @param isOpen tells which waypoints may be used
   * @param from where the leg starts
   * @param fromGround the body the start stands on, or {@code null}
   * @param to where it leads
   * @param toGround the body the destination stands on, or {@code null}
   * @return the waypoints in flying order, none for a straight jump, or {@code null} when no way
   *     past the obstructions exists
   */
  @Nullable
  static List<Waypoint> between(
      @NotNull SystemSpace space,
      @NotNull Predicate<UUID> isOpen,
      @NotNull StarmapPosition from,
      @Nullable Body fromGround,
      @NotNull StarmapPosition to,
      @Nullable Body toGround) {
    List<Sphere> obstacles =
        space.obstacles().stream()
            .filter(sphere -> !sphere.contains(from) && !sphere.contains(to))
            .filter(sphere -> !isGround(sphere, fromGround) && !isGround(sphere, toGround))
            .toList();
    if (isFree(obstacles, from, to)) {
      return List.of();
    }
    List<Waypoint> open =
        space.waypoints().stream().filter(waypoint -> isOpen.test(waypoint.objectId())).toList();
    return new JumpRoute(obstacles, open, from, to).search();
  }

  @Nullable
  private List<Waypoint> search() {
    for (int place = nearest(); place >= 0; place = nearest()) {
      if (place == destination) {
        return wayTo(place);
      }
      settled[place] = true;
      jumpFrom(place);
    }
    return null;
  }

  /**
   * Picks the reached place the shortest way to the destination may lead over.
   *
   * @return its index, or {@code -1} when no reached place is left
   */
  private int nearest() {
    int best = -1;
    double bestMetres = Double.POSITIVE_INFINITY;
    for (int place = 0; place < places.size(); place++) {
      if (settled[place] || Double.isInfinite(metres[place])) {
        continue;
      }
      double whole = metres[place] + places.get(place).distanceTo(places.get(destination));
      if (best < 0 || isBetter(whole, jumps[place], bestMetres, jumps[best])) {
        best = place;
        bestMetres = whole;
      }
    }
    return best;
  }

  private void jumpFrom(int place) {
    for (int next = 0; next < places.size(); next++) {
      if (settled[next]) {
        continue;
      }
      double whole = metres[place] + places.get(place).distanceTo(places.get(next));
      if (isBetter(whole, jumps[place] + 1, metres[next], jumps[next])
          && isFree(obstacles, places.get(place), places.get(next))) {
        metres[next] = whole;
        jumps[next] = jumps[place] + 1;
        previous[next] = place;
      }
    }
  }

  @NotNull
  private List<Waypoint> wayTo(int place) {
    List<Waypoint> way = new ArrayList<>();
    for (int step = previous[place]; step != START; step = previous[step]) {
      way.addFirst(waypoints.get(step - 1));
    }
    return way;
  }

  private static boolean isBetter(double metres, int jumps, double otherMetres, int otherJumps) {
    return metres < otherMetres || (metres == otherMetres && jumps < otherJumps);
  }

  private static boolean isFree(
      @NotNull List<Sphere> obstacles, @NotNull StarmapPosition from, @NotNull StarmapPosition to) {
    return obstacles.stream().noneMatch(sphere -> sphere.blocks(from, to));
  }

  private static boolean isGround(@NotNull Sphere sphere, @Nullable Body ground) {
    return ground != null && ground.objectId().equals(sphere.objectId());
  }
}
