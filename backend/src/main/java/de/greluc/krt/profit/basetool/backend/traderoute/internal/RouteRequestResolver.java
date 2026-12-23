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

import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshotSource;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/**
 * Turns a member's route request into the engine's query and refuses one the current data cannot
 * answer (REQ-TRADE-020 to REQ-TRADE-026).
 */
@Service
@RequiredArgsConstructor
public class RouteRequestResolver {

  /** The most stops of a fresh form (REQ-TRADE-027). */
  private static final int DEFAULT_STOPS = 3;

  private final RouteSnapshotSource snapshots;
  private final RouteShipResolver ships;
  private final TradeRouteProperties properties;

  /**
   * Resolves a request whose shape is already validated.
   *
   * @param request the request
   * @param memberId the member who asks
   * @return the engine's query
   * @throws TradeRouteProblemException when an id names nothing the member may use, or the request
   *     asks for more stops than a search plans
   * @throws BadRequestException when a ship, the terminals or the objective do not go together
   */
  @NotNull
  public RouteQuery resolve(@NotNull RouteRequest request, @NotNull UUID memberId) {
    int maxStops = maxStopsOf(request);
    requireKnownReferences(request, snapshots.current());
    RouteQuery query =
        new RouteQuery(
            ships.resolve(request.ships(), memberId),
            maxStops,
            request.roundTrip(),
            request.startTerminalId(),
            request.endTerminalId(),
            request.objective(),
            request.timeLimitMinutes() == null
                ? null
                : Duration.ofMinutes(request.timeLimitMinutes()),
            request.minimumProfit(),
            request.places(),
            forcedAndNotExcluded(request),
            request.excludedTerminalIds(),
            request.commodities(),
            request.offers());
    requireAllowedEnds(query);
    requireRoomForNamedTerminals(query);
    requireDrivesForTimes(query);
    return query;
  }

  private int maxStopsOf(@NotNull RouteRequest request) {
    int searchLimit = properties.limits().search();
    if (request.maxStops() == null) {
      return Math.min(DEFAULT_STOPS, searchLimit);
    }
    if (request.maxStops() > searchLimit) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT,
          "error.traderoute.stops.aboveSearchLimit");
    }
    return request.maxStops();
  }

  private static void requireKnownReferences(
      @NotNull RouteRequest request, @NotNull RouteSnapshot snapshot) {
    Set<UUID> terminals = snapshot.terminals().keySet();
    requireKnown(
        request.places().starSystemIds(),
        snapshot.starSystemIds(),
        "error.traderoute.unknown.starSystem");
    requireKnown(namedTerminals(request), terminals, "error.traderoute.unknown.terminal");
    requireKnown(request.excludedTerminalIds(), terminals, "error.traderoute.unknown.terminal");
    requireKnown(
        request.commodities().categoryIds(),
        snapshot.categoryIds(),
        "error.traderoute.unknown.category");
    Set<UUID> commodities = snapshot.commodities().keySet();
    requireKnown(
        request.commodities().includedIds(), commodities, "error.traderoute.unknown.commodity");
    requireKnown(
        request.commodities().excludedIds(), commodities, "error.traderoute.unknown.commodity");
  }

  @NotNull
  private static List<UUID> namedTerminals(@NotNull RouteRequest request) {
    return Stream.concat(
            request.forcedTerminalIds().stream(),
            Stream.of(request.startTerminalId(), request.endTerminalId()).filter(Objects::nonNull))
        .toList();
  }

  private static void requireKnown(
      @NotNull Collection<UUID> asked, @NotNull Set<UUID> known, @NotNull String messageKey) {
    if (!known.containsAll(asked)) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_UNKNOWN_REFERENCE, messageKey);
    }
  }

  @NotNull
  private static Set<UUID> forcedAndNotExcluded(@NotNull RouteRequest request) {
    return request.forcedTerminalIds().stream()
        .filter(terminal -> !request.excludedTerminalIds().contains(terminal))
        .collect(Collectors.toUnmodifiableSet());
  }

  private static void requireAllowedEnds(@NotNull RouteQuery query) {
    boolean excludedEnd =
        Stream.of(query.startTerminalId(), query.endTerminalId())
            .filter(Objects::nonNull)
            .anyMatch(query.excludedTerminalIds()::contains);
    if (excludedEnd) {
      throw new BadRequestException("error.traderoute.terminals.endExcluded");
    }
  }

  private static void requireRoomForNamedTerminals(@NotNull RouteQuery query) {
    if (query.namedTerminalIds().size() > query.maxStops()) {
      throw new BadRequestException("error.traderoute.terminals.moreThanStops");
    }
  }

  private static void requireDrivesForTimes(@NotNull RouteQuery query) {
    boolean timed = query.objective().isTimed() || query.timeLimit() != null;
    if (timed && !query.ships().stream().allMatch(RouteShip::driveKnown)) {
      throw new BadRequestException("error.traderoute.objective.unknownDrive");
    }
  }
}
