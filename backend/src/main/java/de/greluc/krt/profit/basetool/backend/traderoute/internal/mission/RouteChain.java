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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The routes one unit flies in the mission's order (REQ-TRADE-103).
 *
 * @param unitId the unit
 * @param links its routes
 * @param transfers the empty flight from each route to the next, one less than the routes
 * @param seconds how long all of it takes, or {@code null} when a part is unknown
 */
public record RouteChain(
    @NotNull UUID unitId,
    @NotNull @Unmodifiable List<Link> links,
    @NotNull @Unmodifiable List<Transfer> transfers,
    @Nullable Double seconds) {

  /** Copies the lists. */
  public RouteChain {
    links = List.copyOf(links);
    transfers = List.copyOf(transfers);
  }

  /**
   * A route of the chain.
   *
   * @param routeId the mission route
   * @param ship the position of the unit's ship in the route's plan
   */
  public record Link(@NotNull UUID routeId, int ship) {}

  /**
   * The empty flight from the last stop of a route to the first one of the next.
   *
   * @param fromTerminalName where the earlier route ends
   * @param toTerminalName where the later route starts
   * @param seconds how long the unit's ship takes, or {@code null} when it is unknown
   * @param metres how far it is, or {@code null} when it is unknown
   */
  public record Transfer(
      @NotNull String fromTerminalName,
      @NotNull String toTerminalName,
      @Nullable Double seconds,
      @Nullable Double metres) {}
}
