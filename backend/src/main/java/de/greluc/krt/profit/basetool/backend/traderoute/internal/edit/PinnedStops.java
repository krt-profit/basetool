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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteScope;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What an optimised route has to have. A pinned stop beats the start and the end terminal of the
 * request, which then may be any stop.
 *
 * @param startTerminalId the first stop, or {@code null} for the engine's choice
 * @param endTerminalId the last stop, or {@code null} for the engine's choice
 * @param required the terminals that must be stops
 * @param positions the pinned stops with their position counted from zero
 * @param removed the terminals the member took off the route
 * @param marks what the member found sold out or unwanted
 */
record PinnedStops(
    @Nullable UUID startTerminalId,
    @Nullable UUID endTerminalId,
    @NotNull @Unmodifiable Set<UUID> required,
    @NotNull @Unmodifiable Map<UUID, Integer> positions,
    @NotNull @Unmodifiable Set<UUID> removed,
    @NotNull @Unmodifiable List<RouteMark> marks) {

  /**
   * Reads what a route is held to.
   *
   * @param draft the route
   * @param request the checked working request
   * @return the terminals and their places
   */
  @NotNull
  static PinnedStops of(@NotNull EditDraft draft, @NotNull RouteRequest request) {
    List<UUID> stops = draft.stops().stream().map(EditedStop::terminalId).toList();
    Map<UUID, Integer> positions = new HashMap<>();
    for (int position = 0; position < stops.size(); position++) {
      if (draft.stops().get(position).pinned()) {
        positions.put(stops.get(position), position);
      }
    }
    UUID start = request.startTerminalId();
    UUID end = request.endTerminalId();
    boolean startHolds = start != null && holds(start, 0, stops, positions);
    boolean endHolds = end != null && holds(end, stops.size() - 1, stops, positions);
    return new PinnedStops(
        startHolds ? start : null,
        endHolds ? end : null,
        Stream.concat(Stream.of(start, end), request.forcedTerminalIds().stream())
            .filter(Objects::nonNull)
            .collect(Collectors.toSet()),
        positions,
        draft.removed(),
        draft.marks());
  }

  /** Whether a terminal is at a place, or may still come there. */
  private static boolean holds(
      @NotNull UUID terminal,
      int place,
      @NotNull List<UUID> stops,
      @NotNull Map<UUID, Integer> positions) {
    return stops.contains(terminal)
        ? stops.get(place).equals(terminal)
        : !positions.containsValue(place);
  }

  @NotNull
  RouteScope scope(int maxStops) {
    return new RouteScope(
        maxStops,
        startTerminalId,
        endTerminalId,
        required,
        positions,
        positions.keySet(),
        Set.of(),
        removed,
        marks);
  }
}
