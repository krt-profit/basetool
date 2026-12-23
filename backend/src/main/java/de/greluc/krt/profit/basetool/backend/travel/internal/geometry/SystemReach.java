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

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Tells which star systems tunnels lead to, whatever the way through a system costs. */
final class SystemReach {

  private SystemReach() {}

  /**
   * Finds the systems one can fly to.
   *
   * @param graph the tunnels
   * @param closures what is closed
   * @param from the system it starts in
   * @return the systems, the start included
   */
  @NotNull
  static Set<UUID> of(
      @NotNull SystemGraph graph, @NotNull Closures closures, @NotNull UUID from) {
    Set<UUID> reached = new HashSet<>(Set.of(from));
    Deque<UUID> open = new ArrayDeque<>(reached);
    while (!open.isEmpty()) {
      UUID system = open.remove();
      for (JumpEdge edge : graph.edges()) {
        if (edge.from().starSystemId().equals(system)
            && closures.isOpen(edge)
            && reached.add(edge.to().starSystemId())) {
          open.add(edge.to().starSystemId());
        }
      }
    }
    return reached;
  }
}
