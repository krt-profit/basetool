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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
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

  /** The longest orders compared with the exhaustive reference (REQ-TRADE-045). */
  private static final int EXACT_PROFIT_STOPS = 4;

  /** The length of stops before any is searched. */
  private static final int NO_LENGTH = 0;

  private final RouteQuery query;
  private final RouteMarket market;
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
  private final Shortlist deferredPairs;
  private final Shortlist quickPairs;
  private final boolean limitedConvoy;
  private final boolean limitedProfitConvoy;
  private List<StopOrder> chains = List.of();
  private boolean cut;
  private boolean comparison;

  /** The trades worth adding with both of their stops at once. */
  private Set<StopOrder> pairs = Set.of();

  /** The orders whose route was offered as an answer. */
  private final Set<StopOrder> offered = new HashSet<>();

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
    RouteGround ground = RouteGround.of(query, snapshot, legTimes);
    this.market = ground.market();
    this.goal = ground.goal();
    this.limitedConvoy =
        query.ships().size() > 1
            && query.ships().stream().anyMatch(ship -> ship.startingCapital() != null);
    this.limitedProfitConvoy = limitedConvoy && goal.objective() == RouteObjective.MAX_PROFIT;
    this.rules = ground.rules();
    this.clock = ground.clock();
    this.evaluator = ground.evaluator();
    this.plans = ground.plans();
    RouteRanking ranking = new RouteRanking(plans, goal);
    this.candidates =
        query.ships().size() == 1
            ? new BestRoutes(effort.answers(), 1, ranking)
            : new BestRoutes(effort.finalists(), ORDERS_PER_FINALIST, ranking);
    this.answers = new BestRoutes(effort.answers(), 1, ranking);
    this.deferredPairs = new Shortlist(effort.pairs());
    this.quickPairs = new Shortlist(effort.pairs(), route -> route.profit() / route.seconds());
    this.tradePairs =
        new TradePairs(market, clock, evaluator.pool().scu(), query.roundTrip(), this::isCut);
  }

  /**
   * Starts with a given route, so that the search finds nothing worse.
   *
   * @param stops the terminals of the route in flying order; it counts only if the request lets
   *     every one of them be a stop there
   * @return this search
   */
  @NotNull
  public RouteSearch startingFrom(@NotNull List<UUID> stops) {
    if (stops.size() >= StopRules.SMALLEST_ROUTE
        && stops.size() <= query.maxStops()
        && market.trades(stops)) {
      StopOrder order = market.orderOf(stops);
      if (rules.allows(order) && evaluator.bound(order).isPresent()) {
        evaluate(order, RouteGoal.NO_ANSWER);
        settle(NO_LENGTH, (_, _) -> {});
      }
    }
    return this;
  }

  /**
   * Runs the search.
   *
   * @param improved takes the best route so far each time a length of stops brought a better one
   *     (REQ-TRADE-041)
   * @return what it found
   */
  @NotNull
  public SearchResult run(@NotNull Consumer<RoutePlan> improved) {
    Set<StopOrder> published = new HashSet<>();
    answers.inOrder().stream()
        .limit(1)
        .filter(route -> published.add(route.order()))
        .forEach(route -> improved.accept(plans.describe(route)));
    List<EvaluatedRoute> found =
        answers((_, routes) ->
            routes.stream()
                .limit(1)
                .filter(route -> published.add(route.order()))
                .forEach(route -> improved.accept(plans.describe(route))));
    return new SearchResult(found.stream().map(plans::describe).toList(), !cut);
  }

  /**
   * Searches for a comparison when the primary search has already found an answer.
   *
   * @return the routes settled before the deadline
   */
  @NotNull
  public SearchResult runComparison() {
    comparison = true;
    return run(_ -> {});
  }

  /**
   * Searches and returns the answers, the best first.
   *
   * @param progress takes every length of stops once it is searched, with the answers so far, which
   *     are those of a request for that length
   */
  @NotNull
  @Unmodifiable
  List<EvaluatedRoute> answers(@NotNull BiConsumer<Integer, List<EvaluatedRoute>> progress) {
    Shortlist required = required();
    boolean oneRequired = rules.required().size() == 1;
    int size = Math.max(StopRules.SMALLEST_ROUTE, rules.required().size());
    Shortlist shorter = shortest(required);
    settle(size, progress);
    if (size + (oneRequired ? 1 : 2) <= query.maxStops()) {
      pairs = tradePairs.best(effort.pairs());
    }
    Shortlist twoShorter = oneRequired ? required : new Shortlist(effort.width());
    while (size < query.maxStops() && !isCut()) {
      size++;
      Shortlist longer = longer(twoShorter, shorter, size);
      twoShorter = shorter;
      shorter = longer;
      settle(size, progress);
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
   * primary search told to stop goes on until it has one.
   *
   * @param size the length of stops searched so far
   * @param progress takes the length and the answers
   */
  private void settle(int size, @NotNull BiConsumer<Integer, List<EvaluatedRoute>> progress) {
    for (EvaluatedRoute candidate : candidates.inOrder()) {
      if (isCut() && comparison) {
        break;
      }
      if (cut && !answers.isEmpty()) {
        if (candidate.payable() && answers.improvedBy(candidate) && isBusy(candidate)) {
          answers.offer(candidate);
        }
        continue;
      }
      if (settled.add(candidate.order())) {
        paid(candidate)
            .filter(route -> goal.isMetBy(route.profit(), route.seconds()))
            .ifPresent(answers::offer);
      }
    }
    progress.accept(size, answers.inOrder());
  }

  /**
   * Plans a route so that every ship pays for its own cargo. A stop at which the ships together
   * could trade may leave none of them anything to do then; the route goes without it.
   *
   * @return the route, or nothing when the stops left cannot be flown
   */
  @NotNull
  private Optional<EvaluatedRoute> paid(@NotNull EvaluatedRoute route) {
    EvaluatedRoute paid = evaluator.payable(route);
    StopOrder busy = withoutIdleStops(paid);
    if (busy.size() == paid.order().size()) {
      return Optional.of(paid);
    }
    return busy.size() < StopRules.SMALLEST_ROUTE
            || !rules.allows(busy)
            || evaluator.bound(busy).isEmpty()
        ? Optional.empty()
        : evaluator.evaluate(busy, RouteGoal.NO_ANSWER).flatMap(this::paid);
  }

  /** Lists every order of the required stops alone. */
  @NotNull
  private Shortlist required() {
    Shortlist shortlist = new Shortlist(effort.width());
    shortlist.offer(
        new EvaluatedRoute(StopOrder.EMPTY, List.of(), 0, 0, RouteGoal.NO_ANSWER, true), false);
    for (int stop : rules.required()) {
      Shortlist longer = new Shortlist(effort.width());
      Set<StopOrder> orders =
          extensions(List.of(shortlist), (order, added) -> rules.insert(order, stop, added));
      grow(longer, prospects(orders));
      shortlist = longer;
    }
    return shortlist;
  }

  /** Starts with every order of two stops, or with the required ones when they are more. */
  @NotNull
  private Shortlist shortest(@NotNull Shortlist required) {
    Shortlist shortlist = required;
    for (int size = rules.required().size() + 1; size <= StopRules.SMALLEST_ROUTE; size++) {
      int width = size == StopRules.SMALLEST_ROUTE ? pairWidth() : Integer.MAX_VALUE;
      Shortlist longer = new Shortlist(width);
      List<Prospect> options =
          prospects(extensions(List.of(shortlist), rules::insertAny), evaluator::initialBound);
      if (size == StopRules.SMALLEST_ROUTE
          && limitedProfitConvoy
          && rules.required().isEmpty()
          && query.maxStops() > size
          && effort.pairs() > 0
          && !query.roundTrip()
          && !isCut()) {
        chains = Prospect.chains(options, market.stops().size(), effort.pairs());
      }
      grow(longer, options);
      shortlist = longer;
    }
    return shortlist;
  }

  /** Two modest trades can fund a third stop even when neither stands out on its own. */
  private int pairWidth() {
    return limitedProfitConvoy ? effort.width() + effort.pairs() : effort.width();
  }

  @NotNull
  private Shortlist longer(@NotNull Shortlist twoShorter, @NotNull Shortlist shorter, int size) {
    Shortlist shortlist = new Shortlist(effort.width());
    List<Shortlist> seeds =
        size == StopRules.SMALLEST_ROUTE + 1
            ? List.of(shorter, deferredPairs, quickPairs)
            : List.of(shorter);
    Set<StopOrder> extended = extensions(seeds, rules::insertAny);
    if (size == StopRules.SMALLEST_ROUTE + 1) {
      extended.addAll(chains);
    }
    grow(shortlist, prospects(extended));
    Set<StopOrder> withPair =
        extensions(
            List.of(twoShorter),
            (order, longer) -> pairs.forEach(pair -> rules.insertPair(order, pair, longer)));
    grow(shortlist, prospects(withPair));
    shortlist.inOrder().stream()
        .limit(effort.climbs())
        .forEach(route -> climb(route, size, shortlist));
    return shortlist;
  }

  /**
   * Lists the distinct orders that grow out of shorter ones.
   *
   * @param shorter the orders to add stops to
   * @param growth lists the longer orders of an order
   * @return the longer orders
   */
  private static @NotNull Set<StopOrder> extensions(
      @NotNull List<Shortlist> shorter,
      @NotNull BiConsumer<StopOrder, Consumer<StopOrder>> growth) {
    Set<StopOrder> longer = new LinkedHashSet<>();
    for (Shortlist source : shorter) {
      for (EvaluatedRoute route : source.inOrder()) {
        growth.accept(route.order(), longer::add);
      }
    }
    return longer;
  }

  /** Selects which orders to extend after evaluating their cargo. */
  private void grow(@NotNull Shortlist shortlist, @NotNull List<Prospect> options) {
    for (Prospect prospect : options) {
      double needed = Math.min(shortlist.threshold(), answerThreshold());
      if (isCut()) {
        return;
      }
      if (timedPair(prospect.order())) {
        // A short trade can leave enough time for a second one even if its own profit is low.
        double floor = quickPairs.threshold() * clock.travelSeconds(prospect.order());
        needed =
            floor > 0
                ? Math.min(needed, Math.nextDown(floor) - goal.tolerance())
                : RouteGoal.NO_ANSWER;
      } else if (prospect.bound() < needed) {
        return;
      }
      if (prospect.bound() >= needed && evaluator.mayReach(prospect.order(), needed)) {
        evaluate(prospect.order(), needed)
            .ifPresent(route -> shortlist.offer(route, isBusy(route)));
      }
    }
  }

  /**
   * Bounds the orders that may be flown and puts the most promising first. An order whose flights
   * and overheads alone take too long for an answer is left out: a further stop takes time as well.
   */
  @NotNull
  private List<Prospect> prospects(@NotNull Collection<StopOrder> orders) {
    return prospects(orders, evaluator::bound);
  }

  private @NotNull List<Prospect> prospects(
      @NotNull Collection<StopOrder> orders,
      @NotNull Function<StopOrder, OptionalDouble> estimate) {
    List<Prospect> prospects = new ArrayList<>();
    double longest = goal.longestSeconds(answerThreshold());
    for (StopOrder order : orders) {
      if (isCut()) {
        break;
      }
      if (clock.travelSeconds(order) > longest) {
        continue;
      }
      estimate.apply(order).ifPresent(bound -> prospects.add(new Prospect(order, bound)));
    }
    prospects.sort(Prospect.BEST_FIRST);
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
      if (evaluator.mayReach(prospect.order(), needed)) {
        EvaluatedRoute neighbour = evaluate(prospect.order(), needed).orElse(null);
        if (neighbour != null && neighbour.value() > value) {
          better = neighbour;
          value = neighbour.value();
        }
      }
    }
    return better;
  }

  /** Returns the value below which no route becomes an answer. */
  private double answerThreshold() {
    return candidates.threshold() - goal.tolerance();
  }

  private boolean timedPair(@NotNull StopOrder order) {
    return effort.pairs() > 0
        && limitedProfitConvoy
        && goal.trims()
        && order.size() == StopRules.SMALLEST_ROUTE;
  }

  /** Evaluates an order and keeps it as an answer when it is one. */
  @NotNull
  private Optional<EvaluatedRoute> evaluate(@NotNull StopOrder order, double needed) {
    boolean pair = order.size() == StopRules.SMALLEST_ROUTE;
    boolean priceByShip =
        limitedConvoy
            && !pair
            && order.size()
                <= (limitedProfitConvoy ? EXACT_PROFIT_STOPS : StopRules.SMALLEST_ROUTE + 1);
    Optional<EvaluatedRoute> evaluated = evaluator.evaluate(order, needed, priceByShip);
    if (pair) {
      // A sale before this pair can fund a purchase that no ship can afford at the start.
      evaluated
          .filter(route -> !route.payable())
          .ifPresent(route -> deferredPairs.offer(route, isBusy(route)));
      evaluated = evaluated.map(evaluator::payable);
    }
    if (timedPair(order)) {
      evaluated
          .filter(route -> route.value() > RouteGoal.NO_ANSWER && isBusy(route))
          .ifPresent(route -> quickPairs.offer(route, true));
    }
    evaluated
        .filter(route -> rules.allows(order) && goal.isMetBy(route.profit(), route.seconds()))
        .ifPresent(this::answerWith);
    return evaluated;
  }

  /** Whether a route has something to do at every stop nobody asked for. */
  private boolean isBusy(@NotNull EvaluatedRoute route) {
    return IntStream.range(0, route.order().size()).noneMatch(position -> isIdle(route, position));
  }

  private boolean isIdle(@NotNull EvaluatedRoute route, int position) {
    return !clock.tradesAt(route, position)
        && !rules.required().contains(route.order().at(position));
  }

  @NotNull
  private StopOrder withoutIdleStops(@NotNull EvaluatedRoute route) {
    StopOrder busy = route.order();
    for (int position = busy.size() - 1; position >= 0; position--) {
      if (isIdle(route, position)) {
        busy = busy.remove(position);
      }
    }
    return busy;
  }

  /**
   * Keeps a route as an answer; one with a stop nobody asked for and nothing to do goes without.
   * The route with the stop stays a candidate too while a ship may still trade there.
   */
  private void answerWith(@NotNull EvaluatedRoute route) {
    StopOrder busy = withoutIdleStops(route);
    boolean idle = busy.size() < route.order().size();
    if ((!idle || mayBecomeBusy(route)) && offered.add(route.order())) {
      offer(route, idle);
    }
    if (idle
        && busy.size() >= StopRules.SMALLEST_ROUTE
        && !offered.contains(busy)
        && evaluator.bound(busy).orElse(RouteGoal.NO_ANSWER) >= answerThreshold()) {
      evaluate(busy, answerThreshold());
    }
  }

  /**
   * Whether a stop with nothing to do for the common purse is worth planning ship by ship: a ship
   * that cannot pay its share may trade there. Under maximum profit such a stop costs nothing, so
   * every detour would tie with the route without it and fill the candidates.
   */
  private boolean mayBecomeBusy(@NotNull EvaluatedRoute route) {
    return !route.payable() && goal.objective() != RouteObjective.MAX_PROFIT;
  }

  /** Checks the ships' budgets before a detour or a route with a minimum profit takes a place. */
  private void offer(@NotNull EvaluatedRoute route, boolean idle) {
    if (!idle && goal.minimumProfit() == 0) {
      candidates.offer(route);
    } else if (route.value() >= answerThreshold()) {
      paid(route)
          .filter(paid -> goal.isMetBy(paid.profit(), paid.seconds()))
          .ifPresent(candidates::offer);
    }
  }
}
