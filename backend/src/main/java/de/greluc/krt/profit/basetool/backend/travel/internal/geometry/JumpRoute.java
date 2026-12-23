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
import de.greluc.krt.profit.basetool.backend.travel.internal.time.JumpPace;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Searches the ways of jumps between two places of one star system whose lines cross no obstruction
 * sphere (REQ-TRADE-012): A* over the waypoints, one unobstructed jump to the destination as the
 * estimate. That estimate is never too high, because a jump over a distance takes less time than
 * several jumps over it.
 *
 * <p>Different ships may be fastest on different ways, so every way no other one beats is kept. A
 * sphere one of the ends lies in, and the body an end stands on, obstruct none of the jumps:
 * leaving and reaching it belongs to the stop.
 */
final class JumpRoute {

  /** The index of the start in {@link #places}; the waypoints follow, the destination is last. */
  private static final int START = 0;

  private final List<Sphere> obstacles;
  private final List<Waypoint> waypoints;
  private final List<JumpPace> paces;
  private final List<StarmapPosition> places;
  private final int destination;

  private final PriorityQueue<Partial> open = new PriorityQueue<>(Partial.BEST_FIRST);

  /** The ways to each place no other one beats. */
  private final List<List<Partial>> unbeaten;

  private JumpRoute(
      @NotNull List<Sphere> obstacles,
      @NotNull List<Waypoint> waypoints,
      @NotNull StarmapPosition from,
      @NotNull StarmapPosition to,
      @NotNull List<JumpPace> paces) {
    this.obstacles = obstacles;
    this.waypoints = waypoints;
    this.paces = paces;
    this.places =
        Stream.of(Stream.of(from), waypoints.stream().map(Waypoint::position), Stream.of(to))
            .flatMap(part -> part)
            .toList();
    this.destination = places.size() - 1;
    this.unbeaten = Stream.<List<Partial>>generate(ArrayList::new).limit(places.size()).toList();
  }

  /**
   * Finds the ways of a leg, each as the waypoints it goes over in flying order.
   *
   * @param space the star system
   * @param isOpen tells which waypoints may be used
   * @param from where the leg starts
   * @param fromGround the body the start stands on, or {@code null}
   * @param to where it leads
   * @param toGround the body the destination stands on, or {@code null}
   * @param paces the pace of each ship, or none for the shortest way
   * @return the ways no other one beats, the one the slowest ship flies fastest first; empty when
   *     none leads past the obstructions
   */
  @NotNull
  @Unmodifiable
  static List<List<Waypoint>> between(
      @NotNull SystemSpace space,
      @NotNull Predicate<UUID> isOpen,
      @NotNull StarmapPosition from,
      @Nullable Body fromGround,
      @NotNull StarmapPosition to,
      @Nullable Body toGround,
      @NotNull List<JumpPace> paces) {
    List<Sphere> obstacles =
        space.obstacles().stream()
            .filter(sphere -> !sphere.contains(from) && !sphere.contains(to))
            .filter(sphere -> !isGround(sphere, fromGround) && !isGround(sphere, toGround))
            .toList();
    if (isFree(obstacles, from, to)) {
      return List.of(List.of());
    }
    List<Waypoint> open =
        space.waypoints().stream().filter(waypoint -> isOpen.test(waypoint.objectId())).toList();
    return new JumpRoute(obstacles, open, from, to, paces).search();
  }

  @NotNull
  @Unmodifiable
  private List<List<Waypoint>> search() {
    List<List<Waypoint>> ways = new ArrayList<>();
    JumpCost start = JumpCost.ofStart(paces);
    jumpFrom(new Partial(START, start, start, null));
    for (Partial best = open.poll(); best != null; best = open.poll()) {
      if (!unbeaten.get(best.place()).contains(best)) {
        continue;
      }
      if (best.place() == destination) {
        ways.add(wayOf(best));
      } else {
        jumpFrom(best);
      }
    }
    return List.copyOf(ways);
  }

  private void jumpFrom(@NotNull Partial partial) {
    StarmapPosition here = places.get(partial.place());
    for (int next = START + 1; next < places.size(); next++) {
      StarmapPosition there = places.get(next);
      if (next == partial.place()) {
        continue;
      }
      JumpCost cost = partial.cost().afterJump(here.distanceTo(there), paces);
      JumpCost least =
          next == destination
              ? cost
              : cost.afterJump(there.distanceTo(places.get(destination)), paces);
      if (!isBeaten(next, cost)
          && !isBeaten(destination, least)
          && isFree(obstacles, here, there)) {
        follow(new Partial(next, cost, least, partial));
      }
    }
  }

  private void follow(@NotNull Partial partial) {
    List<Partial> others = unbeaten.get(partial.place());
    others.removeIf(other -> partial.cost().isNowhereWorseThan(other.cost()));
    others.add(partial);
    open.add(partial);
  }

  private boolean isBeaten(int place, @NotNull JumpCost cost) {
    return unbeaten.get(place).stream().anyMatch(other -> other.cost().isNowhereWorseThan(cost));
  }

  @NotNull
  @Unmodifiable
  private List<Waypoint> wayOf(@NotNull Partial arrived) {
    List<Waypoint> way = new ArrayList<>();
    for (Partial step = arrived.previous();
        step != null && step.place() != START;
        step = step.previous()) {
      way.addFirst(waypoints.get(step.place() - 1));
    }
    return List.copyOf(way);
  }

  private static boolean isFree(
      @NotNull List<Sphere> obstacles, @NotNull StarmapPosition from, @NotNull StarmapPosition to) {
    return obstacles.stream().noneMatch(sphere -> sphere.blocks(from, to));
  }

  private static boolean isGround(@NotNull Sphere sphere, @Nullable Body ground) {
    return ground != null && ground.objectId().equals(sphere.objectId());
  }

  /**
   * A way from the start to a place.
   *
   * @param place the index of the place
   * @param cost what it costs
   * @param least the least it costs once continued to the destination
   * @param previous the way up to the last jump, or {@code null} at the start
   */
  private record Partial(
      int place, @NotNull JumpCost cost, @NotNull JumpCost least, @Nullable Partial previous) {

    static final Comparator<Partial> BEST_FIRST =
        Comparator.comparing(Partial::least, JumpCost.CHEAPEST_FIRST);
  }
}
