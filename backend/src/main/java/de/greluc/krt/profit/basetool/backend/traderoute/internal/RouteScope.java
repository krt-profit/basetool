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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Which stops a computation is about (REQ-TRADE-044).
 *
 * @param maxStops the most stops of the route
 * @param startTerminalId the first stop, or {@code null} for the engine's choice
 * @param endTerminalId the last stop, or {@code null} for the engine's choice
 * @param required the terminals that must be stops
 * @param pinnedPositions the stops that keep their place, with their position counted from zero
 * @param standing the stops of an edited route that stay, whatever the request excludes or avoids
 * @param offered the terminals that may be stops whatever the place filters
 * @param removed the terminals that are no stop, although the request does not exclude them
 * @param marks what the member found sold out or unwanted
 */
public record RouteScope(
    int maxStops,
    @Nullable UUID startTerminalId,
    @Nullable UUID endTerminalId,
    @NotNull @Unmodifiable Set<UUID> required,
    @NotNull @Unmodifiable Map<UUID, Integer> pinnedPositions,
    @NotNull @Unmodifiable Set<UUID> standing,
    @NotNull @Unmodifiable Set<UUID> offered,
    @NotNull @Unmodifiable Set<UUID> removed,
    @NotNull @Unmodifiable List<RouteMark> marks) {

  /** Copies the collections. */
  public RouteScope {
    required = Set.copyOf(required);
    pinnedPositions = Map.copyOf(pinnedPositions);
    standing = Set.copyOf(standing);
    offered = Set.copyOf(offered);
    removed = Set.copyOf(removed);
    marks = List.copyOf(marks);
  }

  /**
   * Leaves the stops to a search.
   *
   * @param request the request
   * @param maxStops the most stops it asks for
   * @return the scope
   */
  @NotNull
  static RouteScope ofSearch(@NotNull RouteRequest request, int maxStops) {
    return new RouteScope(
        maxStops,
        request.startTerminalId(),
        request.endTerminalId(),
        request.forcedTerminalIds(),
        Map.of(),
        Set.of(),
        Set.of(),
        Set.of(),
        List.of());
  }

  /**
   * Fixes the stops, as an edit names them.
   *
   * @param stops the terminals of the route
   * @param marks what the member found sold out or unwanted
   * @return the scope
   */
  @NotNull
  public static RouteScope ofStops(@NotNull Set<UUID> stops, @NotNull List<RouteMark> marks) {
    return new RouteScope(
        Math.max(RouteRequestLimits.MIN_STOPS, stops.size()),
        null,
        null,
        stops,
        Map.of(),
        stops,
        Set.of(),
        Set.of(),
        marks);
  }

  /**
   * Opens the route for one more stop.
   *
   * @param offered the terminals that may be that stop whatever the place filters
   * @return the scope
   */
  @NotNull
  public RouteScope withRoomFor(@NotNull Set<UUID> offered) {
    return new RouteScope(
        standing.size() + 1,
        startTerminalId,
        endTerminalId,
        required,
        pinnedPositions,
        standing,
        offered,
        removed,
        marks);
  }
}
