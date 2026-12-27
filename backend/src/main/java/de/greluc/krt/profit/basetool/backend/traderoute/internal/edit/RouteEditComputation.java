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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCargoMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteFigures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ComputedRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteComputation;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteComputationResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TravelLegTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.CandidateQuestion;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.CandidateSearch;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.ExtraTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.HeldLots;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.PlannedStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RouteEditor;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RoutePlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.StopSuggestion;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.WantedLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.PlannedTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteWork;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Computes the edits of a route on the data they were checked against (REQ-TRADE-044). */
@Component
@RequiredArgsConstructor
class RouteEditComputation {

  private final RouteComputation computation;
  private final RouteDescriber describer;
  private final RouteDiffer differ;
  private final StopChoices choices;

  /**
   * Plans the cargo of given stops.
   *
   * @param edit the edit
   * @param stopped asked between the steps; once it says yes, cargo that does not pay may stay
   * @return the route, or the refusal when a taken alternative does not fit in full
   */
  @NotNull
  RouteWork.Outcome replan(@NotNull PreparedEdit edit, @NotNull BooleanSupplier stopped) {
    TravelLegTimes legs = TravelLegTimes.of(edit.request());
    RouteEditor editor = editorOf(edit, legs, edit.inputs().terminalIds(), stopped);
    List<WantedLot> lots = edit.sequence().place(edit.inputs().planned());
    Optional<RoutePlan> plan =
        switch (edit.inputs().mode()) {
          case REPLAN -> Optional.of(editor.replan());
          case KEEP -> Optional.of(editor.keep(lots));
          case HOLD -> Optional.of(editor.holdBefore(new HeldLots(edit.formerLastStop(), lots)));
          case ADD -> editor.add(lots, edit.inputs().taken());
        };
    return plan.map(route ->
            outcomeOf(edit, List.of(ComputedRoute.of(route, legs)), !stopped.getAsBoolean()))
        .orElseGet(() ->
            new RouteWork.Outcome(
                TradeRouteResult.refused(
                    edit.request().data().version(),
                    edit.request().data().pricesSyncedAt(),
                    TradeRouteProblemCode.TRADE_ROUTE_PATH_NOT_FITTING),
                true,
                currentUntil(edit)));
  }

  /**
   * Searches better stops around the pinned ones. When there are none, the route stays with its
   * cargo planned anew.
   *
   * @param edit the edit
   * @param improved takes the best route so far
   * @param stopped asked again and again; once it says yes, the best found so far is the result
   * @return the route, without any when its stops can no longer be flown
   */
  @NotNull
  RouteWork.Outcome optimise(
      @NotNull PreparedEdit edit,
      @NotNull Consumer<Supplier<TradeRouteResult>> improved,
      @NotNull BooleanSupplier stopped) {
    List<UUID> stops = edit.inputs().terminalIds();
    TravelLegTimes legs = TravelLegTimes.of(edit.request());
    RouteComputationResult found =
        computation.optimise(
            edit.request(),
            stops,
            route -> improved.accept(() -> resultOf(edit, List.of(returned(edit, route, legs)))),
            stopped);
    if (!found.routes().isEmpty()) {
      return outcomeOf(
          edit,
          found.routes().stream().map(route -> returned(edit, route, legs)).toList(),
          found.complete());
    }
    return outcomeOf(
        edit,
        edit.sequence().isOpen(legs)
            ? List.of(ComputedRoute.of(editorOf(edit, legs, stops).replan(), legs))
            : List.of(),
        found.complete());
  }

  /** Lets a found route return to its first stop when the search had to leave that out. */
  @NotNull
  private static ComputedRoute returned(
      @NotNull PreparedEdit edit, @NotNull ComputedRoute found, @NotNull TravelLegTimes legs) {
    if (!edit.returnsApart()) {
      return found;
    }
    List<UUID> stops =
        found.plan().stops().stream()
            .map(PlannedStop::terminalId)
            .collect(Collectors.toCollection(ArrayList::new));
    stops.add(stops.get(Underway.NEXT_LANDING));
    return ComputedRoute.of(editorOf(edit, legs, stops).replan(), legs);
  }

  /**
   * Finds the best terminals for a further stop.
   *
   * @param edit the edit
   * @param stopped asked again and again; once it says yes, the rest is left out
   * @return the terminals
   */
  @NotNull
  RouteWork.Outcome candidates(@NotNull PreparedEdit edit, @NotNull BooleanSupplier stopped) {
    TravelLegTimes legs = TravelLegTimes.of(edit.request());
    List<StopSuggestion> found =
        new CandidateSearch(
                edit.request().query(),
                edit.request().snapshot(),
                legs,
                questionOf(edit),
                edit.missingForced(),
                stopped)
            .run();
    return new RouteWork.Outcome(
        new TradeRouteResult(
            edit.request().data().version(),
            edit.request().data().pricesSyncedAt(),
            List.of(),
            choices.describe(found, figuresNow(edit, legs), edit, legs),
            null,
            null,
            null,
            null),
        !stopped.getAsBoolean(),
        currentUntil(edit));
  }

  /**
   * Finds what else a stop can load.
   *
   * @param edit the edit
   * @param stopped asked again and again; once it says yes, the rest is left out
   * @return the alternatives
   */
  @NotNull
  RouteWork.Outcome alternatives(@NotNull PreparedEdit edit, @NotNull BooleanSupplier stopped) {
    StopSequence sequence = edit.sequence();
    List<ExtraTrade> found =
        editorOf(edit, TravelLegTimes.of(edit.request()), sequence.terminalIds(), stopped)
            .alternatives(
                sequence.place(edit.inputs().planned()),
                Objects.requireNonNull(edit.inputs().position()));
    return new RouteWork.Outcome(
        new TradeRouteResult(
            edit.request().data().version(),
            edit.request().data().pricesSyncedAt(),
            List.of(),
            null,
            choices.describe(found, edit),
            null,
            null,
            null),
        !stopped.getAsBoolean(),
        currentUntil(edit));
  }

  @NotNull
  private static CandidateQuestion questionOf(@NotNull PreparedEdit edit) {
    EditInputs inputs = edit.inputs();
    int position = Objects.requireNonNull(inputs.position());
    HeldLots held =
        inputs.mode() == RouteCargoMode.HOLD
            ? new HeldLots(
                edit.formerLastStop(), edit.sequence().placeAround(position, inputs.planned()))
            : null;
    return new CandidateQuestion(
        inputs.terminalIds(), position, held, inputs.soldCommodityId(), inputs.onward());
  }

  /** Reads the figures of the route without the further stop; one stop alone has none. */
  @Nullable
  private TradeRouteFigures figuresNow(@NotNull PreparedEdit edit, @NotNull TravelLegTimes legs) {
    EditInputs inputs = edit.inputs();
    if (inputs.before() != null || inputs.stops().size() < RouteRequestLimits.MIN_STOPS) {
      return inputs.before();
    }
    RoutePlan plan = editorOf(edit, legs, inputs.terminalIds()).replan();
    return TradeRouteFigures.of(
        edit.shown(
            describer.describe(List.of(ComputedRoute.of(plan, legs)), edit.request()).getFirst()));
  }

  @NotNull
  private RouteWork.Outcome outcomeOf(
      @NotNull PreparedEdit edit, @NotNull List<ComputedRoute> routes, boolean complete) {
    return new RouteWork.Outcome(
        resultOf(edit, routes),
        complete,
        edit.request().data().currentUntil(routes.stream().flatMap(ComputedRoute::offers)));
  }

  @NotNull
  private TradeRouteResult resultOf(
      @NotNull PreparedEdit edit, @NotNull List<ComputedRoute> routes) {
    return TradeRouteResult.ofRoutes(
        edit.request().data().version(),
        edit.request().data().pricesSyncedAt(),
        describer.describe(routes, edit.request()).stream()
            .map(route -> withEdits(route, edit))
            .toList());
  }

  /** Marks what the member did to the stops and compares the cargo with the one before. */
  @NotNull
  private TradeRoute withEdits(@NotNull TradeRoute computed, @NotNull PreparedEdit edit) {
    EditInputs inputs = edit.inputs();
    TradeRoute route = edit.shown(computed);
    Map<UUID, EditedStop> edited =
        edit.shownStops().stream()
            .collect(Collectors.toMap(EditedStop::terminalId, Function.identity()));
    int own = route.ownStops().size();
    List<TradeRouteStop> stops =
        IntStream.range(0, route.stops().size())
            .mapToObj(position -> {
              TradeRouteStop stop = route.stops().get(position);
              EditedStop asked = position < own ? edited.get(stop.terminalId()) : null;
              return asked == null
                  ? stop
                  : stop.withPinned(asked.pinned()).withInserted(asked.inserted());
            })
            .toList();
    Set<UUID> present = stops.stream().map(TradeRouteStop::terminalId).collect(Collectors.toSet());
    return route
        .withStops(stops)
        .withMarks(
            inputs.marks().stream().filter(mark -> present.contains(mark.terminalId())).toList())
        .withRemovedTerminalIds(inputs.removed())
        .withChange(changeOf(route, computed, edit));
  }

  @Nullable
  private TradeRouteChange changeOf(
      @NotNull TradeRoute shown, @NotNull TradeRoute computed, @NotNull PreparedEdit edit) {
    EditInputs inputs = edit.inputs();
    if (inputs.before() == null) {
      return null;
    }
    StopSequence sequence = StopSequence.of(computed);
    RouteEditor editor = editorOf(edit, TravelLegTimes.of(edit.request()), sequence.terminalIds());
    boolean kept = inputs.mode() == RouteCargoMode.KEEP;
    return new TradeRouteChange(
        kept,
        inputs.before(),
        differ.compare(
            edit.shownPlanned(),
            PlannedTrade.of(shown),
            kept,
            trade ->
                edit.computed(trade)
                    .flatMap(planned -> sequence.place(planned).stream())
                    .anyMatch(editor::isOffered)));
  }

  @NotNull
  private static Instant currentUntil(@NotNull PreparedEdit edit) {
    return edit.request().data().currentUntil(edit.request().snapshot().offers().stream());
  }

  @NotNull
  private static RouteEditor editorOf(
      @NotNull PreparedEdit edit, @NotNull TravelLegTimes legs, @NotNull List<UUID> stops) {
    return editorOf(edit, legs, stops, () -> false);
  }

  @NotNull
  private static RouteEditor editorOf(
      @NotNull PreparedEdit edit,
      @NotNull TravelLegTimes legs,
      @NotNull List<UUID> stops,
      @NotNull BooleanSupplier stopped) {
    return new RouteEditor(edit.request().query(), edit.request().snapshot(), legs, stops, stopped);
  }
}
