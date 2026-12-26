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
import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Tells which star systems tunnels lead to, whatever the way through a system costs. */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class SystemReach {

  /** How many closed tunnels the way to each system takes at least. */
  private final Map<UUID, Integer> closedTunnels;

  /**
   * Follows the tunnels out of a system.
   *
   * @param graph the tunnels
   * @param closures what is closed
   * @param from the system
   * @return the systems one gets to, the start included
   */
  @NotNull
  static SystemReach from(
      @NotNull SystemGraph graph, @NotNull Closures closures, @NotNull UUID from) {
    return along(graph.edges(), closures, from);
  }

  /**
   * Whether one can fly to a system.
   *
   * @param system the system
   * @return {@code true} when open tunnels lead there
   */
  boolean isOpenTo(@NotNull UUID system) {
    return Integer.valueOf(0).equals(closedTunnels.get(system));
  }

  /**
   * Whether tunnels lead to a system, closed ones included.
   *
   * @param system the system
   * @return {@code true} when at most a closure prevents the journey
   */
  boolean isJoinedTo(@NotNull UUID system) {
    return closedTunnels.containsKey(system);
  }

  /**
   * Lists why the journey between two systems is prevented: the closures on the ways that take the
   * fewest closed tunnels.
   *
   * @param graph the tunnels
   * @param closures what is closed
   * @param from the system it starts in
   * @param to the system it leads to
   * @return each reason once, none when an open way or no way at all exists
   */
  @NotNull
  static Set<ClosureReason> closuresBetween(
      @NotNull SystemGraph graph,
      @NotNull Closures closures,
      @NotNull UUID from,
      @NotNull UUID to) {
    Set<ClosureReason> reasons = EnumSet.noneOf(ClosureReason.class);
    Map<UUID, Integer> before = from(graph, closures, from).closedTunnels;
    Map<UUID, Integer> after =
        along(
                graph.edges().stream().map(edge -> new JumpEdge(edge.to(), edge.from())).toList(),
                closures,
                to)
            .closedTunnels;
    Integer fewest = before.get(to);
    for (JumpEdge edge : graph.edges()) {
      ClosureReason reason = closures.ofTunnel(JumpConnection.of(edge));
      Integer here = before.get(edge.from().starSystemId());
      Integer there = after.get(edge.to().starSystemId());
      if (reason != null && isOnTheWay(here, there, fewest)) {
        reasons.add(reason);
      }
    }
    return reasons;
  }

  private static boolean isOnTheWay(
      @Nullable Integer before, @Nullable Integer after, @Nullable Integer fewest) {
    return before != null && after != null && fewest != null && before + 1 + after == fewest;
  }

  /** Takes the open tunnels before the closed ones, so the first way to a system is the best. */
  @NotNull
  private static SystemReach along(
      @NotNull List<JumpEdge> edges, @NotNull Closures closures, @NotNull UUID from) {
    Map<UUID, Integer> closed = new HashMap<>(Map.of(from, 0));
    Deque<UUID> open = new ArrayDeque<>(List.of(from));
    while (!open.isEmpty()) {
      UUID system = open.remove();
      int here = closed.getOrDefault(system, 0);
      for (JumpEdge edge : edges) {
        if (!edge.from().starSystemId().equals(system)) {
          continue;
        }
        UUID next = edge.to().starSystemId();
        boolean isOpen = closures.isOpen(edge);
        int there = isOpen ? here : here + 1;
        if (there < closed.getOrDefault(next, Integer.MAX_VALUE)) {
          closed.put(next, there);
          if (isOpen) {
            open.addFirst(next);
          } else {
            open.addLast(next);
          }
        }
      }
    }
    return new SystemReach(closed);
  }
}
