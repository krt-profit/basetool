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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The star systems' jump tunnels as directed edges between gateway orbits (REQ-TRADE-028).
 *
 * @param edges every edge, ordered by the systems it leads from and to
 */
public record SystemGraph(@NotNull @Unmodifiable List<JumpEdge> edges) {

  /**
   * Copies the edges.
   *
   * @param edges every edge
   */
  public SystemGraph {
    edges = List.copyOf(edges);
  }

  /**
   * Lists the jump connections the edges form.
   *
   * @return each connection once, in the order of its first edge
   */
  @NotNull
  @Unmodifiable
  public List<JumpConnection> connections() {
    return edges.stream().map(JumpConnection::of).distinct().toList();
  }
}
