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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.HeldCargo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Compares every terminal a route can take one more stop at (REQ-TRADE-044, REQ-TRADE-054). Under
 * the objective fastest they are compared by the profit per hour. Serves one thread.
 *
 * <p>The ships of a convoy are first compared with one common hold and purse; only the best of
 * those are planned ship by ship, and a few of them even when the comparison is stopped.
 */
public final class CandidateSearch {

  /** How many terminals each ranking shows. */
  private static final int SHOWN = 10;

  /** How many terminals of each ranking a convoy plans ship by ship. */
  private static final int FINALISTS = 20;

  /** How many terminals of each ranking a convoy plans ship by ship even after a stop. */
  private static final int PLANNED_AFTER_STOP = 3;

  private final CandidateQuestion question;
  private final Set<UUID> always;
  private final BooleanSupplier stopped;
  private final RouteGround ground;
  private final GivenOrders orders;
  private final OnwardFlights flights;
  private final StopOrder order;
  private final boolean convoy;

  /**
   * The cargo that stays, cut to today's data. The new stop has no part in it, unless it buys what
   * the ships have aboard; then it is worked out for every stop.
   */
  private @Nullable HeldCargo held;

  /**
   * Prepares the comparison.
   *
   * @param query the request; it names the stops of the route
   * @param snapshot the data
   * @param legTimes the flight times of the request's ships
   * @param question what is asked
   * @param always the terminals shown whatever their rank, among those the request names
   * @param stopped asked for every terminal; once it says yes, the rest is left out
   */
  public CandidateSearch(
      @NotNull RouteQuery query,
      @NotNull RouteSnapshot snapshot,
      @NotNull LegTimes legTimes,
      @NotNull CandidateQuestion question,
      @NotNull Set<UUID> always,
      @NotNull BooleanSupplier stopped) {
    this.question = question;
    this.always = Set.copyOf(always);
    this.stopped = stopped;
    this.ground = RouteGround.of(query, snapshot, legTimes);
    this.orders = new GivenOrders(ground, () -> false);
    this.flights = new OnwardFlights(ground);
    this.order = ground.market().orderOf(question.stops());
    this.convoy = query.ships().size() > 1;
  }

  /**
   * Compares the terminals.
   *
   * @return the ones some ranking shows and those always shown, in no particular order
   */
  @NotNull
  @Unmodifiable
  public List<StopSuggestion> run() {
    List<Candidate> candidates = new ArrayList<>();
    for (int stop : eligible()) {
      if (stopped.getAsBoolean()) {
        break;
      }
      rate(stop, !convoy).ifPresent(candidates::add);
    }
    return shown(convoy ? plannedShipByShip(candidates) : candidates);
  }

  /** Plans the best terminals of both rankings and those always shown for every ship. */
  @NotNull
  private List<Candidate> plannedShipByShip(@NotNull List<Candidate> candidates) {
    Set<Candidate> best = new LinkedHashSet<>(bestHere(candidates, PLANNED_AFTER_STOP));
    best.addAll(bestWithOnward(candidates, PLANNED_AFTER_STOP));
    Set<Candidate> others = new LinkedHashSet<>(bestHere(candidates, FINALISTS));
    others.addAll(bestWithOnward(candidates, FINALISTS));
    candidates.stream().filter(this::isAlwaysShown).forEach(others::add);
    others.removeAll(best);
    return Stream.concat(best.stream(), others.stream().takeWhile(_ -> !stopped.getAsBoolean()))
        .flatMap(finalist -> rate(finalist.stop(), true).stream())
        .toList();
  }

  /** Lists the terminals that are not on the route yet and trade what is asked for. */
  private int @NotNull [] eligible() {
    OptionalInt sold =
        question.soldCommodityId() == null
            ? OptionalInt.empty()
            : ground.market().commodityNumber(question.soldCommodityId());
    if (question.soldCommodityId() != null && sold.isEmpty()) {
      return new int[0];
    }
    return IntStream.range(0, ground.market().stops().size())
        .filter(stop -> !order.contains(stop))
        .filter(stop ->
            sold.isEmpty()
                || ground.market().stops().get(stop).sales().containsKey(sold.getAsInt()))
        .toArray();
  }

  /**
   * Plans the route with a further stop.
   *
   * @param stop the stop
   * @param exact whether to plan every ship on its own
   * @return the route, or nothing when a leg of it is closed
   */
  @NotNull
  private Optional<Candidate> rate(int stop, boolean exact) {
    StopOrder longer = order.insert(question.position(), stop);
    if (ground.clock().travelSeconds(longer) == LegTimes.UNREACHABLE) {
      return Optional.empty();
    }
    EvaluatedRoute route = exact ? planned(longer) : orders.pooled(longer, heldIn(longer));
    OnwardHop hop = question.onward() ? flights.bestFrom(route, exact).orElse(null) : null;
    return Optional.of(
        new Candidate(
            stop,
            route,
            hop,
            new Score(route.profit(), route.seconds(), ground.goal()),
            hop == null
                ? new Score(route.profit(), route.seconds(), ground.goal())
                : new Score(
                    route.profit() + hop.profit(),
                    route.seconds() + hop.seconds(),
                    ground.goal())));
  }

  @NotNull
  private EvaluatedRoute planned(@NotNull StopOrder longer) {
    HeldCargo staying = heldIn(longer);
    return staying == null ? orders.replan(longer) : orders.beyond(longer, staying);
  }

  @Nullable
  private HeldCargo heldIn(@NotNull StopOrder longer) {
    boolean dependsOnStop = ground.evaluator().loaded() != null;
    if ((held == null || dependsOnStop) && question.held() != null) {
      List<CargoPlan> cargo =
          ground.market().cargoOf(question.held().lots(), ground.evaluator().holds().size());
      held = HeldCargo.before(question.held().openFrom(), orders.keep(longer, cargo).plans());
    }
    return held;
  }

  private boolean isAlwaysShown(@NotNull Candidate candidate) {
    return always.contains(ground.market().stops().get(candidate.stop()).terminal().id());
  }

  @NotNull
  private List<StopSuggestion> shown(@NotNull List<Candidate> candidates) {
    List<Candidate> here = bestHere(candidates, SHOWN);
    List<Candidate> onward = question.onward() ? bestWithOnward(candidates, SHOWN) : List.of();
    return candidates.stream()
        .filter(candidate ->
            here.contains(candidate) || onward.contains(candidate) || isAlwaysShown(candidate))
        .map(candidate ->
            new StopSuggestion(
                ground.plans().describe(candidate.route()),
                candidate.hop(),
                placeIn(here, candidate),
                placeIn(onward, candidate),
                candidate.here().overLimit(),
                candidate.route().profit() >= ground.goal().minimumProfit()))
        .toList();
  }

  @Nullable
  private static Integer placeIn(@NotNull List<Candidate> list, @NotNull Candidate candidate) {
    int index = list.indexOf(candidate);
    return index < 0 ? null : index + 1;
  }

  /** Returns the best terminals by the route alone, among those with a trade. */
  @NotNull
  private List<Candidate> bestHere(@NotNull List<Candidate> candidates, int count) {
    return best(candidates.stream().filter(this::trades), Candidate::here, count);
  }

  /** Returns the best terminals by the route and its hop, among those with a trade or a hop. */
  @NotNull
  private List<Candidate> bestWithOnward(@NotNull List<Candidate> candidates, int count) {
    return best(
        candidates.stream().filter(candidate -> candidate.hop() != null || trades(candidate)),
        Candidate::withOnward,
        count);
  }

  private boolean trades(@NotNull Candidate candidate) {
    return ground.clock().tradesAt(candidate.route(), question.position());
  }

  @NotNull
  private static List<Candidate> best(
      @NotNull Stream<Candidate> candidates, @NotNull Function<Candidate, Score> score, int count) {
    return candidates
        .sorted(Comparator.comparing(score).reversed().thenComparingInt(Candidate::stop))
        .limit(count)
        .toList();
  }

  /**
   * A terminal with the route it gives.
   *
   * @param stop its number
   * @param route the route
   * @param hop the best hop after it, or {@code null}
   * @param here the score of the route
   * @param withOnward the score of the route with the hop, {@code here} without one
   */
  private record Candidate(
      int stop,
      @NotNull EvaluatedRoute route,
      @Nullable OnwardHop hop,
      @NotNull Score here,
      @NotNull Score withOnward) {}

  /**
   * How good a route is for the member; one within the time limit beats every other.
   *
   * @param overLimit whether it breaks the limit or cannot tell
   * @param value the profit, or the profit per hour when time counts
   * @param profit the profit
   */
  private record Score(boolean overLimit, double value, long profit) implements Comparable<Score> {

    private Score(long profit, double seconds, @NotNull RouteGoal goal) {
      this(goal.isExceededBy(seconds), goal.rate(profit, seconds), profit);
    }

    @Override
    public int compareTo(@NotNull Score other) {
      int inTime = Boolean.compare(other.overLimit, overLimit);
      int better = inTime == 0 ? Double.compare(value, other.value) : inTime;
      return better == 0 ? Long.compare(profit, other.profit) : better;
    }
  }
}
