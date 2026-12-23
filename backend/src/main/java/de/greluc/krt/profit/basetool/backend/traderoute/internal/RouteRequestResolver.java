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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/**
 * Turns a member's route request into the engine's query and refuses one the current data cannot
 * answer (REQ-TRADE-020 to REQ-TRADE-026, REQ-TRADE-029).
 */
@Service
@RequiredArgsConstructor
public class RouteRequestResolver {

  /** The most stops of a fresh form (REQ-TRADE-027). */
  private static final int DEFAULT_STOPS = 3;

  private final RouteDataSource source;
  private final RouteShipResolver ships;
  private final RouteReferenceResolver references;
  private final RouteReachability reachability;
  private final MemberStopOverheadsService overheads;
  private final TradeRouteProperties properties;
  private final Clock clock;

  /**
   * Resolves a request whose shape is already validated.
   *
   * @param request the request
   * @param memberId the member who asks
   * @return the engine's query, the data to compute it on and the conditions of its legs
   * @throws TradeRouteProblemException when an id names nothing the member may use, the request
   *     asks for more stops than a search plans, or its terminals cannot all reach each other
   * @throws BadRequestException when a ship, the terminals or the objective do not go together
   */
  @NotNull
  public ResolvedRequest resolve(@NotNull RouteRequest request, @NotNull UUID memberId) {
    final int maxStops = maxStopsOf(request);
    List<FlyingShip> flying = ships.resolve(request.ships(), memberId);
    RouteData data = source.current();
    RouteSnapshot snapshot = data.snapshotAt(clock.instant());
    TravelGeometry geometry = data.geometry();
    RouteRequest known = references.resolve(request, snapshot);
    RouteQuery asked =
        new RouteQuery(
            flying.stream().map(FlyingShip::ship).toList(),
            maxStops,
            known.roundTrip(),
            known.startTerminalId(),
            known.endTerminalId(),
            objectiveOf(known, flying),
            known.timeLimitMinutes() == null ? null : Duration.ofMinutes(known.timeLimitMinutes()),
            known.minimumProfit(),
            known.places(),
            known.forcedTerminalIds(),
            known.excludedTerminalIds(),
            known.commodities(),
            known.offers(),
            overheads.effective(memberId),
            known.plannedRuns());
    TravelConditions conditions =
        FlyingShip.conditionsOf(
            flying, RouteReachability.avoidancesOf(known.avoided(), geometry.systemGraph()));
    RouteQuery query = reachability.restrict(asked, conditions, snapshot, geometry);
    requireAllowedEnds(query);
    requireRoomForNamedTerminals(query);
    requireDrivesForTimes(query);
    return new ResolvedRequest(
        query,
        data,
        snapshot,
        conditions,
        RouteReachability.vanished(
            known.avoided(), geometry.systemGraph(), snapshot.starSystemIds()));
  }

  /** Reads the objective; without a known drive a fresh form has only maximum profit to offer. */
  @NotNull
  private static RouteObjective objectiveOf(
      @NotNull RouteRequest request, @NotNull List<FlyingShip> flying) {
    if (request.objective() != null) {
      return request.objective();
    }
    boolean timesKnown = flying.stream().map(FlyingShip::ship).allMatch(RouteShip::driveKnown);
    return timesKnown ? RouteObjective.PROFIT_PER_HOUR : RouteObjective.MAX_PROFIT;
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
