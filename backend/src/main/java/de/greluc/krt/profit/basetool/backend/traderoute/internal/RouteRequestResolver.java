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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.StopOverheads;
import de.greluc.krt.profit.basetool.backend.travel.api.RouteAvoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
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
   * Resolves a request for a search whose shape is already validated.
   *
   * @param request the request
   * @param memberId the member who asks
   * @return the engine's query, the data to compute it on and the conditions of its legs
   * @throws TradeRouteProblemException when an id names nothing the member may use, the request
   *     asks for more stops than a search plans, its terminals cannot all reach each other, or a
   *     ship, the terminals or the objective do not go together
   */
  @NotNull
  public ResolvedRequest resolve(@NotNull RouteRequest request, @NotNull UUID memberId) {
    return resolve(request, memberId, Map.of());
  }

  /**
   * Resolves a search with anonymous grid evidence from the mission board.
   *
   * @param request the request
   * @param memberId the member who asks
   * @param grids the current grids by entry, counted from zero
   * @return the engine inputs
   */
  @NotNull
  public ResolvedRequest resolve(
      @NotNull RouteRequest request,
      @NotNull UUID memberId,
      @NotNull Map<Integer, ShipGrids> grids) {
    int maxStops = stopsOf(request);
    requireSearchable(maxStops);
    return resolve(
        request, memberId, Set.of(), known -> RouteScope.ofSearch(known, maxStops), grids);
  }

  /**
   * Resolves a request for given stops.
   *
   * @param request the request
   * @param memberId the member who asks
   * @param standIns the entries whose type stands in for a hangar ship the member no longer has
   * @param scoping chooses the stops, given the request without what nobody knows any more
   * @return the engine's query, the data to compute it on and the conditions of its legs
   * @throws TradeRouteProblemException when an id names nothing the member may use, the stops
   *     cannot all reach each other, or a ship, the terminals or the objective do not go together
   */
  @NotNull
  public ResolvedRequest resolve(
      @NotNull RouteRequest request,
      @NotNull UUID memberId,
      @NotNull Set<Integer> standIns,
      @NotNull Function<RouteRequest, RouteScope> scoping) {
    return resolve(request, memberId, standIns, scoping, Map.of());
  }

  /**
   * Resolves a request for given stops with the grids selected for a mission.
   *
   * @param request the request
   * @param memberId the member who asks
   * @param standIns the entries whose type stands in for a hangar ship
   * @param scoping chooses the stops
   * @param grids the current grids by entry, counted from zero
   * @return the engine inputs
   */
  @NotNull
  public ResolvedRequest resolve(
      @NotNull RouteRequest request,
      @NotNull UUID memberId,
      @NotNull Set<Integer> standIns,
      @NotNull Function<RouteRequest, RouteScope> scoping,
      @NotNull Map<Integer, ShipGrids> grids) {
    List<FlyingShip> flying =
        grids.isEmpty()
            ? ships.resolve(request.ships(), memberId, standIns)
            : ships.resolve(request.ships(), memberId, standIns, grids);
    RouteData data = source.current();
    RouteSnapshot now = data.snapshotAt(clock.instant());
    TravelGeometry geometry = data.geometry();
    RouteRequest named = references.resolve(request, now);
    RouteAvoidances existing =
        RouteReachability.existing(named.avoided(), geometry.systemGraph(), now.starSystemIds());
    RouteRequest known = named.withAvoided(existing);
    RouteScope scope = scoping.apply(known);
    references.requireStops(scope.standing(), now);
    RouteSnapshot snapshot =
        now.withOffers(
            planned(MarkedOffers.of(now.offers(), scope.marks()), known.safetyMarginPercent()));
    TravelConditions conditions =
        FlyingShip.conditionsOf(flying, known.avoided().in(geometry.systemGraph()));
    UnaryOperator<Set<UUID>> counting =
        forced ->
            RouteReachability.counting(
                forced, scope.standing(), conditions.avoided(), snapshot, geometry);
    RouteQuery asked =
        new RouteQuery(
            flying.stream().map(FlyingShip::ship).toList(),
            scope.maxStops(),
            known.roundTrip(),
            scope.startTerminalId(),
            scope.endTerminalId(),
            objectiveOf(known, flying),
            known.timeLimitMinutes() == null ? null : Duration.ofMinutes(known.timeLimitMinutes()),
            known.minimumProfit(),
            known.places(),
            counting.apply(scope.required()),
            union(known.excludedTerminalIds(), scope.removed()),
            scope.pinnedPositions(),
            known.commodities(),
            known.offers(),
            timesOf(known, memberId),
            known.plannedRuns());
    RouteQuery query =
        reachability.restrict(asked, scope.standing(), conditions, snapshot, geometry);
    requireAllowedEnds(query);
    requireRoomForNamedTerminals(query);
    requireDrivesForTimes(query);
    return new ResolvedRequest(
        known,
        offering(scope.offered(), query),
        counting.apply(known.forcedTerminalIds()),
        data,
        snapshot,
        conditions,
        flying.stream().map(FlyingShip::described).toList(),
        sizeOf(named.avoided()) - sizeOf(existing));
  }

  @NotNull
  @Unmodifiable
  private static List<RouteOffer> planned(@NotNull List<RouteOffer> offers, int safetyMargin) {
    return offers.stream().map(offer -> offer.withSafetyMargin(safetyMargin)).toList();
  }

  @NotNull
  private StopOverheads timesOf(@NotNull RouteRequest request, @NotNull UUID memberId) {
    RouteStopTimes times =
        request.stopTimes() == null
            ? overheads.effective(memberId)
            : overheads.withDefaults(request.stopTimes());
    return StopOverheads.of(times.stopOverheads(), times.convoySurcharges());
  }

  private static int sizeOf(@NotNull RouteAvoidances avoided) {
    return avoided.connections().size() + avoided.starSystemIds().size();
  }

  @NotNull
  private static Set<UUID> union(@NotNull Set<UUID> some, @NotNull Set<UUID> others) {
    Set<UUID> all = new HashSet<>(some);
    all.addAll(others);
    return all;
  }

  /** Lets some terminals be stops whatever the place filters, unless they are excluded. */
  @NotNull
  private static RouteQuery offering(@NotNull Set<UUID> offered, @NotNull RouteQuery query) {
    Set<UUID> forced = new HashSet<>(offered);
    forced.removeAll(query.excludedTerminalIds());
    forced.addAll(query.forcedTerminalIds());
    return query.withForcedTerminalIds(forced);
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

  /**
   * Returns the most stops a request asks for.
   *
   * @param request the request
   * @return its number, or a fresh form's as far as a search plans that many
   */
  public int stopsOf(@NotNull RouteRequest request) {
    return request.maxStops() == null
        ? Math.min(DEFAULT_STOPS, properties.limits().search())
        : request.maxStops();
  }

  /**
   * Lowers the most stops of an earlier request to what a search plans today.
   *
   * @param request the request
   * @return the request, unchanged when it asks for no more than that
   */
  @NotNull
  public RouteRequest withinSearchLimit(@NotNull RouteRequest request) {
    int most = properties.limits().search();
    return stopsOf(request) <= most ? request : request.withMaxStops(most);
  }

  /**
   * Refuses a search over more stops than one plans (REQ-TRADE-033).
   *
   * @param stops the most stops
   * @throws TradeRouteProblemException with {@code TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT}
   */
  public void requireSearchable(int stops) {
    if (stops > properties.limits().search()) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT,
          "error.traderoute.stops.aboveSearchLimit");
    }
  }

  private static void requireAllowedEnds(@NotNull RouteQuery query) {
    boolean excludedEnd =
        Stream.of(query.startTerminalId(), query.endTerminalId())
            .filter(Objects::nonNull)
            .anyMatch(query.excludedTerminalIds()::contains);
    if (excludedEnd) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_END_EXCLUDED, "error.traderoute.terminals.endExcluded");
    }
  }

  private static void requireRoomForNamedTerminals(@NotNull RouteQuery query) {
    if (query.namedTerminalIds().size() > query.maxStops()) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_TOO_MANY_TERMINALS,
          "error.traderoute.terminals.moreThanStops");
    }
  }

  private static void requireDrivesForTimes(@NotNull RouteQuery query) {
    boolean timed = query.objective().isTimed() || query.timeLimit() != null;
    if (timed && !query.ships().stream().allMatch(RouteShip::driveKnown)) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_DRIVE_UNKNOWN,
          "error.traderoute.objective.unknownDrive");
    }
  }
}
