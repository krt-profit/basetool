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

import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteAlternativesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCandidatesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCargoMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEditStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOptimiseRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteReplanRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteTakenTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteFigures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ResolvedRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteRequestResolver;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteScope;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ShipGrids;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightState;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.PlannedTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Checks the edits of a route and resolves them on the current data (REQ-TRADE-050). */
@Component
@RequiredArgsConstructor
class EditPreparation {

  /** An edit that takes everything from its base. */
  private static final RouteEdit UNCHANGED = new RouteEdit(null, null, null, null, null);

  private final JobRoutes routes;
  private final FlightRoutes flights;
  private final RouteRequestResolver resolver;
  private final TradeRouteProperties properties;

  /**
   * Prepares the cargo of given stops.
   *
   * @param asked the edit
   * @param owner who asks
   * @return the checked edit
   * @throws TradeRouteProblemException when the base, the stops, the marks or the mode do not fit
   */
  @NotNull
  PreparedEdit replan(@NotNull RouteReplanRequest asked, @NotNull JobOwner owner) {
    EditDraft draft = draft(asked.edit(), owner);
    requireRoute(draft);
    RouteCargoMode mode = asked.mode();
    if (mode != RouteCargoMode.REPLAN) {
      requireBase(draft);
    }
    Integer appended = mode == RouteCargoMode.HOLD ? appendedPosition(draft) : null;
    PreparedEdit edit =
        prepared(
            draft, owner, mode, asked.taken(), new StopAsked(appended), UnaryOperator.identity());
    if (mode == RouteCargoMode.ADD) {
      requireOffered(edit);
    }
    return edit;
  }

  /**
   * Prepares the cargo of a stored route's stops anew.
   *
   * @param request the stored request
   * @param stored the stored route
   * @param standIns the entries whose type stands in for a hangar ship the member no longer has
   * @param grids the current grids by entry, counted from zero
   * @param owner who asks
   * @return the checked edit
   * @throws TradeRouteProblemException when the request names something that is gone, a stop is
   *     missing or out of reach, the route has more stops than today's limit, or a ship cannot fly
   *     it any more
   */
  @NotNull
  PreparedEdit recheck(
      @NotNull RouteRequest request,
      @NotNull TradeRoute stored,
      @NotNull Set<Integer> standIns,
      @NotNull Map<Integer, ShipGrids> grids,
      @NotNull JobOwner owner) {
    EditDraft draft = EditDraft.of(UNCHANGED, request, stored);
    requireRoute(draft);
    Set<UUID> stops = Set.copyOf(terminalsOf(draft.stops()));
    ResolvedRequest resolved =
        resolver.resolve(
            draft.request(),
            owner.memberId(),
            standIns,
            _ -> RouteScope.ofStops(stops, draft.marks()),
            grids);
    return prepared(draft, draft, resolved, RouteCargoMode.REPLAN, List.of(), new StopAsked(null));
  }

  /**
   * Prepares the cargo of a flight's open stops anew.
   *
   * @param flight the flight
   * @param owner who asks
   * @return the checked edit
   * @throws TradeRouteProblemException when today's data no longer has a stop, or none is in reach
   */
  @NotNull
  PreparedEdit replanFlight(@NotNull FlightBase flight, @NotNull JobOwner owner) {
    FlightState state = flight.state();
    return prepared(
        EditDraft.of(UNCHANGED, state.request(), state.route()).withFlight(flight),
        owner,
        RouteCargoMode.REPLAN,
        List.of(),
        new StopAsked(null),
        UnaryOperator.identity());
  }

  /**
   * Prepares the search for better stops around the pinned ones.
   *
   * @param asked the edit
   * @param owner who asks
   * @return the checked edit
   * @throws TradeRouteProblemException when the base, the stops or the marks do not fit, or the
   *     route has more stops than a search plans
   */
  @NotNull
  PreparedEdit optimise(@NotNull RouteOptimiseRequest asked, @NotNull JobOwner owner) {
    EditDraft draft = draft(asked.edit(), owner);
    requireBase(draft);
    return searchable(draft, owner, Map.of());
  }

  /**
   * Prepares the search for better stops around some of a stored route's.
   *
   * @param request the request to search with
   * @param stored the stored route
   * @param pinned the terminals of the route that keep their position
   * @param owner who asks
   * @param grids the current grids by entry, counted from zero
   * @return the checked edit
   * @throws TradeRouteProblemException when the request names something that is gone, or the route
   *     has more stops than a search plans
   */
  @NotNull
  PreparedEdit optimise(
      @NotNull RouteRequest request,
      @NotNull TradeRoute stored,
      @NotNull Set<UUID> pinned,
      @NotNull JobOwner owner,
      @NotNull Map<Integer, ShipGrids> grids) {
    List<RouteEditStop> stops =
        stored.ownStops().stream()
            .map(TradeRouteStop::terminalId)
            .map(terminal -> new RouteEditStop(terminal, pinned.contains(terminal)))
            .toList();
    return searchable(
        EditDraft.of(new RouteEdit(null, null, stops, null, null), request, stored), owner, grids);
  }

  @NotNull
  private PreparedEdit searchable(
      @NotNull EditDraft asked, @NotNull JobOwner owner, @NotNull Map<Integer, ShipGrids> grids) {
    requireRoute(asked);
    resolver.requireSearchable(asked.stops().size());
    EditDraft draft = asked.on(resolver.withinSearchLimit(asked.request()), asked.stops());
    int maxStops = Math.max(resolver.stopsOf(draft.request()), draft.stops().size());
    FlightCut cut = cutOf(draft);
    EditDraft searched = cut == null ? draft : cut.searched(draft);
    int mostStops = cut == null ? maxStops : cut.mostStops(maxStops, draft);
    ResolvedRequest resolved =
        resolver.resolve(
            searched.request(),
            owner.memberId(),
            Set.of(),
            known -> FlightCut.named(PinnedStops.of(searched, known).scope(mostStops)),
            grids);
    return prepared(
        draft, searched, resolved, RouteCargoMode.REPLAN, List.of(), new StopAsked(null));
  }

  /**
   * Prepares the choice of a further stop.
   *
   * @param asked the edit
   * @param owner who asks
   * @return the checked edit
   * @throws TradeRouteProblemException when the base, the stops, the marks or the position do not
   *     fit, or only an appended stop could hold the earlier cargo
   */
  @NotNull
  PreparedEdit candidates(@NotNull RouteCandidatesRequest asked, @NotNull JobOwner owner) {
    EditDraft draft = started(draft(asked.edit(), owner));
    requireStops(draft, 1, properties.limits().route() - 1);
    if (asked.position() < firstOpenPosition(draft) || asked.position() > draft.stops().size()) {
      throw invalidPosition();
    }
    if (draft.request().forcedTerminalIds().size() > properties.limits().route()) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_TOO_MANY_TERMINALS,
          "error.traderoute.terminals.moreThanStops");
    }
    if (asked.holdEarlierCargo()) {
      requireBase(draft);
      if (!PreparedEdit.isAppend(
          asked.position(), terminalsOf(draft.stops()), draft.request().endTerminalId())) {
        throw onlyAnAppendHolds();
      }
    }
    Set<UUID> missing = new HashSet<>(draft.request().forcedTerminalIds());
    terminalsOf(draft.stops()).forEach(missing::remove);
    return prepared(
        draft,
        owner,
        asked.holdEarlierCargo() ? RouteCargoMode.HOLD : RouteCargoMode.REPLAN,
        List.of(),
        new StopAsked(asked.position(), asked.soldCommodityId(), leavesRoomFor(asked, draft)),
        scope -> scope.withRoomFor(missing));
  }

  /**
   * Prepares the choice of more cargo at a stop.
   *
   * @param asked the edit
   * @param owner who asks
   * @return the checked edit
   * @throws TradeRouteProblemException when the base, the stops, the marks or the stop do not fit
   */
  @NotNull
  PreparedEdit alternatives(@NotNull RouteAlternativesRequest asked, @NotNull JobOwner owner) {
    EditDraft draft = draft(asked.edit(), owner);
    requireRoute(draft);
    requireBase(draft);
    if (asked.stop() < firstOpenStop(draft) || asked.stop() >= draft.stops().size()) {
      throw invalidPosition();
    }
    return prepared(
        draft,
        owner,
        RouteCargoMode.ADD,
        List.of(),
        new StopAsked(asked.stop()),
        UnaryOperator.identity());
  }

  /** Refuses a taken trade that today's offers no longer hold; whether it fits shows the job. */
  private static void requireOffered(@NotNull PreparedEdit edit) {
    ResolvedRequest request = edit.request();
    List<UUID> landings = new ArrayList<>(edit.inputs().terminalIds());
    if (request.query().roundTrip()) {
      landings.add(landings.getFirst());
    }
    Set<Offered> offered =
        request.snapshot().offers().stream()
            .map(offer -> new Offered(offer.terminalId(), offer.commodityId(), offer.side()))
            .collect(Collectors.toSet());
    for (RouteTakenTrade trade : edit.inputs().taken()) {
      if (trade.buyStop() < 0
          || trade.buyStop() >= trade.sellStop()
          || trade.sellStop() >= landings.size()
          || !offered.contains(
              new Offered(landings.get(trade.buyStop()), trade.commodityId(), TradeSide.PURCHASE))
          || !offered.contains(
              new Offered(landings.get(trade.sellStop()), trade.commodityId(), TradeSide.SALE))) {
        throw new TradeRouteProblemException(
            TradeRouteProblemCode.TRADE_ROUTE_PATH_NOT_FITTING, "error.traderoute.edit.path");
      }
    }
  }

  @NotNull
  private EditDraft draft(@NotNull RouteEdit edit, @NotNull JobOwner owner) {
    if (edit.base() == null) {
      return EditDraft.without(edit);
    }
    if (edit.base().isFlight()) {
      FlightBase flight = flights.read(edit.base(), owner);
      FlightState state = flight.state();
      EditDraft draft =
          EditDraft.of(edit, state.request(), state.route())
              .withFlight(flight)
              .withBasedOn(MemberHoldings.of(state.request(), state.ships()));
      new FlightCut(state).requireDoneUnchanged(draft);
      return draft;
    }
    JobRoute base = routes.read(edit.base(), owner);
    return EditDraft.of(edit, base.request(), base.route()).withBasedOn(base.holdings());
  }

  @Nullable
  private static FlightCut cutOf(@NotNull EditDraft draft) {
    return draft.flight() == null ? null : new FlightCut(draft.flight().state());
  }

  /** Returns the first stop whose cargo can change. */
  private static int firstOpenStop(@NotNull EditDraft draft) {
    return draft.flight() == null ? 0 : draft.flight().state().position().openStop();
  }

  /** Returns the first position a new stop can take; a flight's next stop stays the next one. */
  private static int firstOpenPosition(@NotNull EditDraft draft) {
    return draft.flight() == null ? 0 : firstOpenStop(draft) + 1;
  }

  /** Builds a route from the request's start terminal when nothing is there yet. */
  @NotNull
  private static EditDraft started(@NotNull EditDraft draft) {
    if (!draft.stops().isEmpty()) {
      return draft;
    }
    UUID start = draft.request().startTerminalId();
    if (start == null) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_BUILD_START_INVALID,
          "error.traderoute.edit.buildStart");
    }
    return new EditDraft(
        draft.request(),
        List.of(new EditedStop(start, false, false)),
        draft.marks(),
        draft.removed(),
        draft.base(),
        draft.flight(),
        draft.basedOn());
  }

  @NotNull
  private PreparedEdit prepared(
      @NotNull EditDraft draft,
      @NotNull JobOwner owner,
      @NotNull RouteCargoMode mode,
      @NotNull List<RouteTakenTrade> taken,
      @NotNull StopAsked stop,
      @NotNull UnaryOperator<RouteScope> scoping) {
    FlightCut cut = cutOf(draft);
    EditDraft planned = cut == null ? draft : cut.rest(draft);
    Set<UUID> stops = new HashSet<>(terminalsOf(planned.stops()));
    stops.remove(Underway.ABOARD);
    ResolvedRequest resolved =
        resolver.resolve(
            planned.request(),
            owner.memberId(),
            Set.of(),
            _ -> scoping.apply(RouteScope.ofStops(stops, draft.marks())));
    return prepared(draft, planned, resolved, mode, taken, stop);
  }

  @NotNull
  private static PreparedEdit prepared(
      @NotNull EditDraft draft,
      @NotNull EditDraft planned,
      @NotNull ResolvedRequest resolved,
      @NotNull RouteCargoMode mode,
      @NotNull List<RouteTakenTrade> taken,
      @NotNull StopAsked stop) {
    TradeRoute base = draft.base();
    if (mode != RouteCargoMode.REPLAN
        && base != null
        && base.ships().size() != resolved.ships().size()) {
      throw unusableBase("error.traderoute.edit.otherShips");
    }
    boolean kept = mode == RouteCargoMode.KEEP;
    FlightCut cut = cutOf(draft);
    EditInputs inputs =
        new EditInputs(
            planned.stops(),
            draft.marks(),
            known(draft.removed(), resolved.snapshot()),
            mode,
            cut == null ? plannedBefore(base, kept) : cut.planned(kept),
            figuresBefore(base, kept),
            cut == null ? taken : taken.stream().map(cut::landed).toList(),
            cut == null || stop.position() == null
                ? stop.position()
                : (Integer) cut.landingOf(stop.position()),
            stop.soldCommodityId(),
            stop.onward(),
            EditInputs.AskedStops.of(resolved.request()));
    return cut == null || draft.flight() == null
        ? new PreparedEdit(resolved, inputs, null, draft.basedOn())
        : new PreparedEdit(
            cut.loaded(resolved),
            inputs,
            new FlightEdit(draft.flight(), cut, draft),
            draft.basedOn());
  }

  /** Leaves out the terminals the data does not hold. */
  @NotNull
  private static Set<UUID> known(@NotNull Set<UUID> removed, @NotNull RouteSnapshot snapshot) {
    return removed.stream()
        .filter(snapshot.terminals()::containsKey)
        .collect(Collectors.toUnmodifiableSet());
  }

  @NotNull
  private static List<PlannedTrade> plannedBefore(@Nullable TradeRoute base, boolean kept) {
    if (base == null) {
      return List.of();
    }
    return kept ? PlannedTrade.ofLastFullPlan(base) : PlannedTrade.of(base);
  }

  @Nullable
  private static TradeRouteFigures figuresBefore(@Nullable TradeRoute base, boolean kept) {
    if (base == null) {
      return null;
    }
    TradeRouteChange change = base.change();
    return kept && change != null && change.keptPlan()
        ? change.before()
        : TradeRouteFigures.of(base);
  }

  private void requireRoute(@NotNull EditDraft draft) {
    requireStops(draft, RouteRequestLimits.MIN_STOPS, properties.limits().route());
  }

  private static void requireStops(@NotNull EditDraft draft, int fewest, int most) {
    List<UUID> stops = terminalsOf(draft.stops());
    if (stops.size() < fewest || stops.size() > most || Set.copyOf(stops).size() < stops.size()) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_STOPS_INVALID, "error.traderoute.edit.stops");
    }
  }

  private static void requireBase(@NotNull EditDraft draft) {
    if (draft.base() == null) {
      throw unusableBase("error.traderoute.edit.baseMissing");
    }
  }

  /** Whether a further flight can follow the new stop that the route does not have yet. */
  private boolean leavesRoomFor(@NotNull RouteCandidatesRequest asked, @NotNull EditDraft draft) {
    List<UUID> stops = terminalsOf(draft.stops());
    return !draft.request().roundTrip()
        && asked.position() == stops.size()
        && !stops.getLast().equals(draft.request().endTerminalId())
        && stops.size() + 1 < properties.limits().route();
  }

  /** Finds the appended stop; with any other change the earlier cargo cannot be held. */
  private static int appendedPosition(@NotNull EditDraft draft) {
    List<UUID> before = StopSequence.of(Objects.requireNonNull(draft.base())).terminalIds();
    List<UUID> stops = terminalsOf(draft.stops());
    for (int position = 0; position < stops.size(); position++) {
      List<UUID> others = new ArrayList<>(stops);
      others.remove(position);
      if (others.equals(before)
          && PreparedEdit.isAppend(position, before, draft.request().endTerminalId())) {
        return position;
      }
    }
    throw onlyAnAppendHolds();
  }

  @NotNull
  private static List<UUID> terminalsOf(@NotNull List<EditedStop> stops) {
    return stops.stream().map(EditedStop::terminalId).toList();
  }

  @NotNull
  private static TradeRouteProblemException unusableBase(@NotNull String messageKey) {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE, messageKey);
  }

  @NotNull
  private static TradeRouteProblemException onlyAnAppendHolds() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_HOLD_NOT_ALLOWED, "error.traderoute.edit.hold");
  }

  @NotNull
  private static TradeRouteProblemException invalidPosition() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_POSITION_INVALID, "error.traderoute.edit.position");
  }

  /**
   * One side of a commodity at a terminal.
   *
   * @param terminalId the terminal
   * @param commodityId the commodity
   * @param side what the route does with it there
   */
  private record Offered(
      @NotNull UUID terminalId, @NotNull UUID commodityId, @NotNull TradeSide side) {}

  /**
   * The stop an edit asks about.
   *
   * @param position its position, or {@code null} when it asks about none
   * @param soldCommodityId the commodity a further stop has to buy, or {@code null}
   * @param onward whether to estimate the best flight after a further stop
   */
  private record StopAsked(
      @Nullable Integer position, @Nullable UUID soldCommodityId, boolean onward) {

    private StopAsked(@Nullable Integer position) {
      this(position, null, false);
    }
  }
}
