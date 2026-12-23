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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingTimes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Searches the best routes of a request (REQ-TRADE-033). The same request on the same data gives
 * the same routes on every run; a search serves one thread.
 *
 * <p>Routes of two stops are compared one by one. Longer ones grow by one stop at a time: every
 * order on the shortlist takes every further terminal at every position, the best of them form the
 * next shortlist, and the first ones climb by single changes to a local optimum. No step looks at
 * how many stops are still allowed, so allowing more stops never gives a worse route.
 */
public final class RouteSearch {

  /**
   * How many orders of the same terminals a convoy plans ship by ship. Which one suits its ships'
   * own cash best shows only then.
   */
  private static final int ORDERS_PER_FINALIST = 6;

  private final RouteQuery query;
  private final SearchEffort effort;
  private final BooleanSupplier stopped;
  private final StopRules rules;
  private final RouteGoal goal;
  private final RouteEvaluator evaluator;
  private final RouteClock clock;
  private final RoutePlans plans;
  private final BestRoutes candidates;
  private final BestRoutes answers;
  private final TradePairs tradePairs;
  private boolean cut;

  /** The trades worth adding with both of their stops at once. */
  private Set<StopOrder> pairs = Set.of();

  /** The orders some climb already looked around. */
  private final Set<StopOrder> climbed = new HashSet<>();

  /** The orders that are answers already or turned out to be none. */
  private final Set<StopOrder> settled = new HashSet<>();

  /**
   * Prepares a search.
   *
   * @param query the request
   * @param snapshot the data
   * @param legTimes the flight times of the request's ships
   * @param effort how thoroughly to search
   * @param stopped asked again and again; once it says yes, the search ends with what it has
   */
  public RouteSearch(
      @NotNull RouteQuery query,
      @NotNull RouteSnapshot snapshot,
      @NotNull LegTimes legTimes,
      @NotNull SearchEffort effort,
      @NotNull BooleanSupplier stopped) {
    this.query = query;
    this.effort = effort;
    this.stopped = stopped;
    this.goal = RouteGoal.of(query);
    RouteMarket market = RouteMarket.of(query, snapshot);
    this.rules = new StopRules(query, market);
    this.clock =
        new RouteClock(
            query,
            market,
            new LoadingTimes(snapshot.loading(), query.places().loadingModes()),
            legTimes);
    this.evaluator = new RouteEvaluator(query, market, clock, goal);
    this.plans = new RoutePlans(market, clock);
    RouteRanking ranking = new RouteRanking(plans, goal);
    this.candidates =
        query.ships().size() == 1
            ? new BestRoutes(effort.answers(), 1, ranking)
            : new BestRoutes(effort.finalists(), ORDERS_PER_FINALIST, ranking);
    this.answers = new BestRoutes(effort.answers(), 1, ranking);
    this.tradePairs = new TradePairs(market, clock, evaluator.commonScu());
  }

  /**
   * Runs the search.
   *
   * @return what it found
   */
  @NotNull
  public SearchResult run() {
    List<RoutePlan> routes = answers().stream().map(plans::describe).toList();
    return new SearchResult(routes, !cut);
  }

  /** Searches and returns the answers, the best first. */
  @NotNull
  @Unmodifiable
  List<EvaluatedRoute> answers() {
    Shortlist twoShorter = new Shortlist(effort.width());
    Shortlist shorter = shortest();
    settle();
    int size = Math.max(StopRules.SMALLEST_ROUTE, rules.required().size());
    if (size + 1 < query.maxStops()) {
      pairs = tradePairs.best(effort.pairs());
    }
    while (size < query.maxStops() && !isCut()) {
      size++;
      Shortlist longer = longer(twoShorter, shorter, size);
      twoShorter = shorter;
      shorter = longer;
      settle();
    }
    return answers.inOrder();
  }

  /** Asks whether to stop; once told so, the search stays cut. */
  private boolean isCut() {
    if (!cut) {
      cut = stopped.getAsBoolean();
    }
    return cut;
  }

  /**
   * Turns the candidates into answers, each planned so that every ship pays for its own cargo. A
   * search told to stop goes on until it has one.
   */
  private void settle() {
    for (EvaluatedRoute candidate : candidates.inOrder()) {
      if (isCut() && !answers.inOrder().isEmpty()) {
        return;
      }
      if (settled.add(candidate.order())) {
        EvaluatedRoute route = evaluator.payable(candidate);
        if (goal.isMetBy(route.profit(), route.seconds())) {
          answers.offer(route);
        }
      }
    }
  }

  /** Starts with every order of two stops, or with the required ones when they are more. */
  @NotNull
  private Shortlist shortest() {
    Shortlist shortlist = new Shortlist(effort.width());
    shortlist.offer(
        new EvaluatedRoute(StopOrder.EMPTY, List.of(), 0, 0, RouteGoal.NO_ANSWER, true), false);
    for (int stop : rules.required()) {
      Shortlist longer = new Shortlist(effort.width());
      grow(shortlist, longer, (order, orders) -> rules.insert(order, stop, orders));
      shortlist = longer;
    }
    for (int size = rules.required().size() + 1; size <= StopRules.SMALLEST_ROUTE; size++) {
      int width = size == StopRules.SMALLEST_ROUTE ? effort.width() : Integer.MAX_VALUE;
      Shortlist longer = new Shortlist(width);
      grow(shortlist, longer, rules::insertAny);
      shortlist = longer;
    }
    return shortlist;
  }

  @NotNull
  private Shortlist longer(@NotNull Shortlist twoShorter, @NotNull Shortlist shorter, int size) {
    Shortlist shortlist = new Shortlist(effort.width());
    grow(shorter, shortlist, rules::insertAny);
    grow(
        twoShorter,
        shortlist,
        (order, longer) -> pairs.forEach(pair -> rules.insertPair(order, pair, longer)));
    shortlist.inOrder().stream()
        .limit(effort.climbs())
        .forEach(route -> climb(route, size, shortlist));
    return shortlist;
  }

  /**
   * Evaluates every order that grows out of shorter ones.
   *
   * @param shorter the orders to add stops to
   * @param shortlist takes the longer ones
   * @param growth lists the longer orders of an order
   */
  private void grow(
      @NotNull Shortlist shorter,
      @NotNull Shortlist shortlist,
      @NotNull BiConsumer<StopOrder, Consumer<StopOrder>> growth) {
    Set<StopOrder> longer = new LinkedHashSet<>();
    for (EvaluatedRoute route : shorter.inOrder()) {
      growth.accept(route.order(), longer::add);
    }
    for (Prospect prospect : prospects(longer)) {
      double needed = Math.min(shortlist.threshold(), answerThreshold());
      if (prospect.bound() < needed || isCut()) {
        return;
      }
      EvaluatedRoute route = evaluate(prospect.order(), needed);
      shortlist.offer(route, isBusy(route));
    }
  }

  /** Bounds the orders that may be flown and puts the most promising first. */
  @NotNull
  private List<Prospect> prospects(@NotNull Collection<StopOrder> orders) {
    List<Prospect> prospects = new ArrayList<>();
    for (StopOrder order : orders) {
      if (isCut()) {
        break;
      }
      evaluator.bound(order).ifPresent(bound -> prospects.add(new Prospect(order, bound)));
    }
    prospects.sort(
        Comparator.comparingDouble(Prospect::bound).reversed().thenComparing(Prospect::order));
    return prospects;
  }

  /** Changes a route step by step, each time to its best neighbour, until none is better. */
  private void climb(@NotNull EvaluatedRoute start, int maxStops, @NotNull Shortlist shortlist) {
    EvaluatedRoute current = start;
    while (current != null && climbed.add(current.order())) {
      if (current.order().size() == maxStops) {
        shortlist.offer(current, isBusy(current));
      }
      current = bestNeighbour(current, maxStops);
    }
  }

  @Nullable
  private EvaluatedRoute bestNeighbour(@NotNull EvaluatedRoute route, int maxStops) {
    EvaluatedRoute better = null;
    double value = route.value();
    for (Prospect prospect : prospects(rules.neighbours(route.order(), maxStops))) {
      double needed = Math.min(value, answerThreshold());
      if (prospect.bound() < needed || isCut()) {
        break;
      }
      EvaluatedRoute neighbour = evaluate(prospect.order(), needed);
      if (neighbour.value() > value) {
        better = neighbour;
        value = neighbour.value();
      }
    }
    return better;
  }

  /** Returns the value below which no route becomes an answer. */
  private double answerThreshold() {
    return candidates.threshold() - goal.tolerance();
  }

  /** Evaluates an order and keeps it as an answer when it is one. */
  @NotNull
  private EvaluatedRoute evaluate(@NotNull StopOrder order, double needed) {
    EvaluatedRoute route = evaluator.evaluate(order, needed);
    if (rules.allows(order) && goal.isMetBy(route.profit(), route.seconds())) {
      answerWith(route);
    }
    return route;
  }

  /** Whether a route has something to do at every stop nobody asked for. */
  private boolean isBusy(@NotNull EvaluatedRoute route) {
    return IntStream.range(0, route.order().size()).noneMatch(position -> isIdle(route, position));
  }

  private boolean isIdle(@NotNull EvaluatedRoute route, int position) {
    return !clock.tradesAt(route, position)
        && !rules.required().contains(route.order().at(position));
  }

  /**
   * Keeps a route as an answer; one with a stop nobody asked for and nothing to do goes without.
   */
  private void answerWith(@NotNull EvaluatedRoute route) {
    StopOrder busy = route.order();
    for (int position = busy.size() - 1; position >= 0; position--) {
      if (isIdle(route, position)) {
        busy = busy.remove(position);
      }
    }
    if (busy.size() == route.order().size()) {
      offer(route);
    } else if (busy.size() >= StopRules.SMALLEST_ROUTE) {
      evaluate(busy, answerThreshold());
    }
  }

  /**
   * Offers a route to the candidates. The common purse can reach a minimum profit that the ships
   * miss with their own cash, so there each of them has to pay first.
   */
  private void offer(@NotNull EvaluatedRoute route) {
    if (goal.minimumProfit() == 0) {
      candidates.offer(route);
    } else if (route.value() >= answerThreshold()) {
      EvaluatedRoute paid = evaluator.payable(route);
      if (goal.isMetBy(paid.profit(), paid.seconds())) {
        candidates.offer(paid);
      }
    }
  }

  /** An order and the value it cannot exceed. */
  private record Prospect(@NotNull StopOrder order, double bound) {}
}
