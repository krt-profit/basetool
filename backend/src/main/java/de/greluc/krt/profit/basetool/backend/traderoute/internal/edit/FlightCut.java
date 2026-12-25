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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteTakenTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ResolvedRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteScope;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightState;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownRoute;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Cuts the edit of a flight down to the part that can still change (REQ-TRADE-066): the stops from
 * the one the convoy is at or flies to, with the cargo aboard before them as {@link
 * Underway#ABOARD}. Before the first tick at the first stop that part is the whole route.
 */
final class FlightCut {

  private final FlightState state;
  private final FlownRoute flown;
  private final boolean underway;
  private final int openStop;

  /**
   * Reads a flight.
   *
   * @param state the flight
   */
  FlightCut(@NotNull FlightState state) {
    this.state = state;
    this.flown = new FlownRoute(state);
    this.underway = state.isUnderway();
    this.openStop = state.position().openStop();
  }

  /**
   * Refuses an edit of what is done, of the stop the convoy is at or flies to, or of the ships.
   *
   * @param draft the edit of the whole route
   * @throws TradeRouteProblemException when one of them changes
   */
  void requireDoneUnchanged(@NotNull EditDraft draft) {
    if (!draft.request().ships().equals(state.request().ships())) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE, "error.traderoute.edit.otherShips");
    }
    List<UUID> before = state.route().ownStops().stream().map(TradeRouteStop::terminalId).toList();
    List<UUID> stops = draft.stops().stream().map(EditedStop::terminalId).toList();
    int fixed = Math.min(openStop + 1, before.size());
    boolean returning = openStop >= before.size();
    if (stops.size() < fixed
        || !stops.subList(0, fixed).equals(before.subList(0, fixed))
        || (returning && !(draft.request().roundTrip() && stops.equals(before)))) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_STOPS_INVALID, "error.traderoute.edit.flownStops");
    }
  }

  /** Whether a stop, or a new one at that position, is still open to a change. */
  boolean isOpen(int stop) {
    return stop >= openStop;
  }

  /**
   * Cuts an edit down to the rest of the route.
   *
   * @param draft the edit of the whole route
   * @return the edit of the rest; its ships fly with their frozen values and the cash at hand
   */
  @NotNull
  EditDraft rest(@NotNull EditDraft draft) {
    if (!underway) {
      return draft.on(draft.request().withShips(frozenShips()), startPinned(draft.stops()));
    }
    List<EditedStop> stops = new ArrayList<>();
    stops.add(new EditedStop(Underway.ABOARD, true, false));
    stops.addAll(draft.stops().subList(openStop, draft.stops().size()));
    if (draft.request().roundTrip()) {
      stops.add(new EditedStop(draft.stops().getFirst().terminalId(), false, false));
    }
    EditedStop next = stops.get(Underway.NEXT_LANDING);
    stops.set(Underway.NEXT_LANDING, new EditedStop(next.terminalId(), true, next.inserted()));
    return draft.on(restRequest(draft), stops);
  }

  /**
   * Whether the return of a round trip has to be added after a search, since its terminal is
   * already the stop the search starts from.
   *
   * @param draft the edit of the whole route
   * @return {@code true} at the first stop of a round trip after the first tick
   */
  boolean returnsApart(@NotNull EditDraft draft) {
    return underway && openStop == 0 && draft.request().roundTrip();
  }

  /** Cuts an edit down to the rest a search works on, without a return it cannot plan. */
  @NotNull
  EditDraft searched(@NotNull EditDraft draft) {
    EditDraft rest = rest(draft);
    return returnsApart(draft)
        ? rest.on(
            rest.request().withEndTerminalId(null),
            rest.stops().subList(0, rest.stops().size() - 1))
        : rest;
  }

  /**
   * Returns how many stops a search may plan, the cargo aboard not counted.
   *
   * @param maxStops the most stops of the whole route
   * @param draft the edit of the whole route
   * @return the stops from the open one on, a return it plans included
   */
  int mostStops(int maxStops, @NotNull EditDraft draft) {
    boolean returns = underway && draft.request().roundTrip() && !returnsApart(draft);
    return maxStops - openStop + (returns ? 1 : 0);
  }

  @NotNull
  private static List<EditedStop> startPinned(@NotNull List<EditedStop> stops) {
    List<EditedStop> pinned = new ArrayList<>(stops);
    EditedStop start = pinned.getFirst();
    pinned.set(0, new EditedStop(start.terminalId(), true, start.inserted()));
    return pinned;
  }

  /** Describes each ship by its frozen values, with whole aUEC of the cash it has at hand. */
  @NotNull
  private List<RouteShipEntry> frozenShips() {
    List<@Nullable Long> cash = state.cashAtHand();
    return IntStream.range(0, state.ships().size())
        .mapToObj(number -> {
          RouteJobShip ship = state.ships().get(number);
          Long hundredths = cash.get(number);
          return new RouteShipEntry(
              ship.shipTypeId(),
              null,
              null,
              null,
              ship.values().scu() - ship.plannedScu(),
              hundredths == null ? null : Math.max(0, RouteDescriber.wholeAuec(hundredths)),
              null,
              ship.values());
        })
        .toList();
  }

  /** Asks of the rest what the whole route is still to give; no limit goes below zero. */
  @NotNull
  private RouteRequest restRequest(@NotNull EditDraft draft) {
    RouteRequest asked = draft.request();
    UUID first = draft.stops().getFirst().terminalId();
    Set<UUID> done = flown.doneTerminals(asked.roundTrip());
    Set<UUID> excluded = new HashSet<>(asked.excludedTerminalIds());
    excluded.addAll(done);
    if (asked.roundTrip()) {
      excluded.remove(first);
    }
    Set<UUID> forced = new HashSet<>(asked.forcedTerminalIds());
    forced.removeAll(done);
    UUID end = asked.roundTrip() ? first : asked.endTerminalId();
    return new RouteRequest(
        frozenShips(),
        asked.maxStops() == null ? null : asked.maxStops() - flown.offset(),
        false,
        null,
        end == null || done.contains(end) ? null : end,
        asked.objective(),
        timeLeft(asked),
        profitLeft(asked),
        asked.places(),
        forced,
        excluded,
        asked.commodities(),
        asked.offers(),
        asked.avoided(),
        asked.plannedRuns(),
        asked.stopTimes());
  }

  @Nullable
  private Integer timeLeft(@NotNull RouteRequest asked) {
    Double done = flown.doneSeconds();
    if (asked.timeLimitMinutes() == null || done == null) {
      return asked.timeLimitMinutes();
    }
    double returning = asked.roundTrip() ? state.route().stops().getFirst().overheadSeconds() : 0;
    return (int)
        Math.max(
            0,
            asked.timeLimitMinutes() - Duration.ofSeconds((long) (done - returning)).toMinutes());
  }

  @Nullable
  private Long profitLeft(@NotNull RouteRequest asked) {
    return asked.minimumProfit() == null
        ? null
        : Math.max(0, asked.minimumProfit() - RouteDescriber.wholeAuec(state.done().earned()));
  }

  /** Leaves the cargo aboard out of what the data has to know as stops. */
  @NotNull
  static RouteScope named(@NotNull RouteScope scope) {
    Map<UUID, Integer> positions = new HashMap<>(scope.pinnedPositions());
    positions.remove(Underway.ABOARD);
    return new RouteScope(
        scope.maxStops(),
        scope.startTerminalId(),
        scope.endTerminalId(),
        without(scope.required()),
        positions,
        without(scope.standing()),
        scope.offered(),
        scope.removed(),
        scope.marks());
  }

  @NotNull
  private static Set<UUID> without(@NotNull Set<UUID> terminals) {
    Set<UUID> named = new HashSet<>(terminals);
    named.remove(Underway.ABOARD);
    return named;
  }

  /**
   * Puts the cargo aboard before the stops of a checked request.
   *
   * @param resolved the request for the rest
   * @return the request with where the flight stands
   */
  @NotNull
  ResolvedRequest loaded(@NotNull ResolvedRequest resolved) {
    if (!underway) {
      return resolved;
    }
    RouteQuery query = resolved.query();
    Set<UUID> forced = new HashSet<>(query.forcedTerminalIds());
    forced.add(Underway.ABOARD);
    Map<UUID, Integer> pinned = new HashMap<>(query.pinnedPositions());
    pinned.put(Underway.ABOARD, 0);
    return resolved.withQuery(
        query
            .withMaxStops(query.maxStops() + 1)
            .withForcedTerminalIds(forced)
            .withPinnedPositions(pinned)
            .withUnderway(flown.underway()));
  }

  /** Turns a stop of the whole route into its landing of the rest. */
  int landingOf(int stop) {
    return underway ? stop - flown.offset() : stop;
  }

  /** Turns a landing of the rest into its stop of the whole route. */
  int stopOf(int landing) {
    return underway ? landing + flown.offset() : landing;
  }

  @NotNull
  RouteTakenTrade landed(@NotNull RouteTakenTrade trade) {
    return new RouteTakenTrade(
        trade.commodityId(), landingOf(trade.buyStop()), landingOf(trade.sellStop()), trade.scu());
  }

  /**
   * Reads the cargo that can still be carried, whatever became of the rest of the plan.
   *
   * @return the trades, those of the cargo aboard bought at {@link Underway#ABOARD}
   */
  @NotNull
  @Unmodifiable
  List<PlannedTrade> planned() {
    if (!underway) {
      return PlannedTrade.of(state.route());
    }
    List<UUID> terminals =
        Stream.concat(
                Stream.of(Underway.ABOARD),
                state.route().stops().subList(openStop, state.route().stops().size()).stream()
                    .map(TradeRouteStop::terminalId))
            .toList();
    return flown.restLots().stream()
        .map(lot ->
            new PlannedTrade(
                lot.commodityId(),
                terminals.get(lot.buyStop()),
                terminals.get(lot.sellStop()),
                lot.scuPerShip()))
        .toList();
  }

  /** Lists as what a trade of the whole route can appear in the rest. */
  @NotNull
  Stream<PlannedTrade> inRest(@NotNull PlannedTrade trade) {
    int stop =
        state.route().ownStops().stream()
            .map(TradeRouteStop::terminalId)
            .toList()
            .indexOf(trade.buyTerminalId());
    return underway && stop >= 0 && stop <= openStop
        ? Stream.of(
            trade,
            new PlannedTrade(
                trade.commodityId(), Underway.ABOARD, trade.sellTerminalId(), trade.scuPerShip()))
        : Stream.of(trade);
  }

  /** Joins a planned rest with what is done. */
  @NotNull
  TradeRoute whole(@NotNull TradeRoute rest, boolean roundTrip) {
    return underway ? flown.joined(rest, roundTrip) : rest;
  }
}
