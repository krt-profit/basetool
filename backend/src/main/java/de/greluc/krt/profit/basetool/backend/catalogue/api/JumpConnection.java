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

import java.util.Comparator;
import org.jetbrains.annotations.NotNull;

/**
 * A jump connection: the edges between the same two gateways, whichever direction they run
 * (REQ-TRADE-028). It is named by its two systems.
 *
 * @param first the gateway in the system whose name sorts first
 * @param second the gateway at the other end
 */
public record JumpConnection(@NotNull JumpGateway first, @NotNull JumpGateway second) {

  /** Orders the two ends, so both directions of a tunnel give an equal connection. */
  private static final Comparator<JumpGateway> END_ORDER =
      Comparator.comparing(JumpGateway::starSystemName).thenComparing(JumpGateway::orbitId);

  /**
   * Names the connection an edge belongs to.
   *
   * @param edge either direction of the tunnel
   * @return the connection between its two gateways
   */
  @NotNull
  public static JumpConnection of(@NotNull JumpEdge edge) {
    return END_ORDER.compare(edge.from(), edge.to()) <= 0
        ? new JumpConnection(edge.from(), edge.to())
        : new JumpConnection(edge.to(), edge.from());
  }
}
