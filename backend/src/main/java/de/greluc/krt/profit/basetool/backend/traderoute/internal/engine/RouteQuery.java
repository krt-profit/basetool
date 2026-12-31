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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import java.time.Duration;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A validated request as the engine takes it: every id exists, every ship stands on its own and
 * every value is set.
 *
 * @param ships the ships that fly, one per ship
 * @param maxStops the most stops of the route
 * @param roundTrip whether the route ends at its first stop
 * @param startTerminalId the first stop, or {@code null}
 * @param endTerminalId the last stop, or {@code null}
 * @param objective what to optimise
 * @param timeLimit the longest duration, or {@code null}
 * @param minimumProfit the least profit in aUEC, or {@code null}
 * @param places where stops may lie
 * @param forcedTerminalIds the terminals that must be stops, none of them excluded
 * @param excludedTerminalIds the terminals that are never stops
 * @param pinnedPositions the stops that keep their place, with their position counted from zero
 * @param commodities which commodities may be traded
 * @param offers how good data and ratings must be
 * @param overheads how long a stop takes besides its loading
 * @param plannedRuns how often the route is to be flown on today's stock and demand
 * @param underway where the flight stands whose rest is planned, or {@code null} for a whole route
 */
public record RouteQuery(
    @NotNull @Unmodifiable List<RouteShip> ships,
    @With int maxStops,
    boolean roundTrip,
    @Nullable UUID startTerminalId,
    @Nullable UUID endTerminalId,
    @NotNull RouteObjective objective,
    @Nullable Duration timeLimit,
    @Nullable Long minimumProfit,
    @NotNull RoutePlaceFilters places,
    @With @NotNull @Unmodifiable Set<UUID> forcedTerminalIds,
    @With @NotNull @Unmodifiable Set<UUID> excludedTerminalIds,
    @With @NotNull @Unmodifiable Map<UUID, Integer> pinnedPositions,
    @With @NotNull RouteCommodityFilters commodities,
    @With @NotNull RouteOfferFilters offers,
    @NotNull StopOverheads overheads,
    int plannedRuns,
    @With @Nullable Underway underway) {

  /** Copies the lists. */
  public RouteQuery {
    ships = List.copyOf(ships);
    forcedTerminalIds = Set.copyOf(forcedTerminalIds);
    excludedTerminalIds = Set.copyOf(excludedTerminalIds);
    pinnedPositions = Map.copyOf(pinnedPositions);
  }

  /**
   * Creates a request for a whole route.
   *
   * @param ships the ships that fly, one per ship
   * @param maxStops the most stops of the route
   * @param roundTrip whether the route ends at its first stop
   * @param startTerminalId the first stop, or {@code null}
   * @param endTerminalId the last stop, or {@code null}
   * @param objective what to optimise
   * @param timeLimit the longest duration, or {@code null}
   * @param minimumProfit the least profit in aUEC, or {@code null}
   * @param places where stops may lie
   * @param forcedTerminalIds the terminals that must be stops, none of them excluded
   * @param excludedTerminalIds the terminals that are never stops
   * @param pinnedPositions the stops that keep their place, with their position counted from zero
   * @param commodities which commodities may be traded
   * @param offers how good data and ratings must be
   * @param overheads how long a stop takes besides its loading
   * @param plannedRuns how often the route is to be flown on today's stock and demand
   */
  public RouteQuery(
      @NotNull List<RouteShip> ships,
      int maxStops,
      boolean roundTrip,
      @Nullable UUID startTerminalId,
      @Nullable UUID endTerminalId,
      @NotNull RouteObjective objective,
      @Nullable Duration timeLimit,
      @Nullable Long minimumProfit,
      @NotNull RoutePlaceFilters places,
      @NotNull Set<UUID> forcedTerminalIds,
      @NotNull Set<UUID> excludedTerminalIds,
      @NotNull Map<UUID, Integer> pinnedPositions,
      @NotNull RouteCommodityFilters commodities,
      @NotNull RouteOfferFilters offers,
      @NotNull StopOverheads overheads,
      int plannedRuns) {
    this(
        ships,
        maxStops,
        roundTrip,
        startTerminalId,
        endTerminalId,
        objective,
        timeLimit,
        minimumProfit,
        places,
        forcedTerminalIds,
        excludedTerminalIds,
        pinnedPositions,
        commodities,
        offers,
        overheads,
        plannedRuns,
        null);
  }

  /**
   * Returns every terminal the route must visit: the forced and the pinned ones, the start and the
   * end.
   *
   * @return their ids, each once
   */
  @NotNull
  @Unmodifiable
  public Set<UUID> namedTerminalIds() {
    return Stream.of(
            forcedTerminalIds.stream(),
            pinnedPositions.keySet().stream(),
            Stream.ofNullable(startTerminalId),
            Stream.ofNullable(endTerminalId))
        .flatMap(Function.identity())
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Returns the same request on given stops.
   *
   * @param stops the terminals, whatever the request excludes
   * @return the request that names just these
   */
  @NotNull
  public RouteQuery onStops(@NotNull Collection<UUID> stops) {
    Set<UUID> excluded = new HashSet<>(excludedTerminalIds);
    excluded.removeAll(stops);
    return new RouteQuery(
        ships,
        stops.size(),
        roundTrip,
        null,
        null,
        objective,
        timeLimit,
        minimumProfit,
        places,
        Set.copyOf(stops),
        excluded,
        Map.of(),
        commodities,
        offers,
        overheads,
        plannedRuns,
        underway);
  }
}
