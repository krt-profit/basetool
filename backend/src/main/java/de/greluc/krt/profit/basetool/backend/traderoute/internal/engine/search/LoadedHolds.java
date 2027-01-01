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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoHold;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlanner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.HeldCargo;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.StopOffers;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The holds of ships that start with cargo aboard. As much of it as the stops ahead buy is sold,
 * whatever it earns; the rest stays aboard, takes its room and is no part of a plan.
 */
final class LoadedHolds {

  /** The landing that stands for the cargo aboard. */
  private static final int ABOARD_LANDING = 0;

  private final RouteMarket market;

  /** The planned holds with the cash at hand and the trades done. */
  private final List<CargoHold> holds;

  private final List<Load> loads;

  /**
   * Takes over what the ships have aboard.
   *
   * @param underway where the flight stands
   * @param market the terminals ahead
   * @param holds the planned hold and the cash at hand of each ship
   */
  LoadedHolds(
      @NotNull Underway underway, @NotNull RouteMarket market, @NotNull List<CargoHold> holds) {
    this.market = market;
    this.holds =
        IntStream.range(0, holds.size())
            .mapToObj(ship -> holds.get(ship).withClosed(closed(underway, ship)))
            .toList();
    this.loads =
        underway.cargo().stream()
            .map(cargo ->
                new Load(
                    market.commodityNumber(cargo.commodityId()).orElse(Load.UNTRADED),
                    cargo.scuPerShip(),
                    cargo.price()))
            .toList();
  }

  @NotNull
  private Set<CargoHold.ClosedTrade> closed(@NotNull Underway underway, int ship) {
    Set<CargoHold.ClosedTrade> closed = new HashSet<>();
    for (Underway.Closed trade : underway.closed()) {
      if (trade.ship() == ship) {
        market
            .commodityNumber(trade.commodityId())
            .ifPresent(number ->
                closed.add(new CargoHold.ClosedTrade(number, Underway.NEXT_LANDING, trade.side())));
      }
    }
    return closed;
  }

  /**
   * Keeps the requested trades and finds buyers for cargo that lost its planned sale.
   *
   * @param stops what each landing trades
   * @param wanted where the cargo is to be sold if possible, by ship
   * @param planner the cargo planner
   * @return the trades still possible for each ship
   */
  @NotNull
  List<CargoPlan> keep(
      @NotNull List<StopOffers> stops,
      @NotNull List<CargoPlan> wanted,
      @NotNull CargoPlanner planner) {
    int limit = holds.getFirst().maxDistinctCommodities();
    boolean overLimit =
        limit > 0
            && loads.size() > limit
            && IntStream.range(0, holds.size())
                .anyMatch(ship ->
                    loads.stream().filter(load -> load.scuPerShip().get(ship) > 0).count() > limit);
    HeldCargo held = allocate(stops, wanted, overLimit && canShareDemand());
    List<CargoPlan> plans =
        planner.keepBeyond(
            stops, holdsFor(held.ships()), wanted, overLimit ? held : held.asPlanned());
    return withoutRemainder(plans, stops, held);
  }

  boolean canShareDemand() {
    return holds.size() > 1 && holds.getFirst().maxDistinctCommodities() > 0;
  }

  /** Plans competing sales together with the cargo that can replace them. */
  @NotNull
  List<CargoPlan> replan(@NotNull List<StopOffers> stops, @NotNull CargoPlanner planner) {
    HeldCargo held =
        allocate(stops, Collections.nCopies(holds.size(), CargoPlan.EMPTY), canShareDemand());
    List<CargoPlan> plans = planner.planBeyond(stops, holdsFor(held.ships()), held);
    return withoutRemainder(plans, stops, held);
  }

  @NotNull
  private static List<CargoPlan> withoutRemainder(
      @NotNull List<CargoPlan> plans, @NotNull List<StopOffers> stops, @NotNull HeldCargo held) {
    return held.retained().isEmpty()
        ? plans
        : plans.stream().map(plan -> withoutRemainder(plan, stops.size())).toList();
  }

  @NotNull
  private static CargoPlan withoutRemainder(@NotNull CargoPlan plan, int end) {
    if (plan.lots().stream().noneMatch(lot -> lot.sellStop() == end)) {
      return plan;
    }
    return new CargoPlan(plan.lots().stream().filter(lot -> lot.sellStop() < end).toList());
  }

  @NotNull
  private HeldCargo allocate(
      @NotNull List<StopOffers> stops, @NotNull List<CargoPlan> wanted, boolean flexible) {
    Map<Integer, Integer> left = new HashMap<>();
    List<List<CargoLot>> lots = new ArrayList<>();
    holds.forEach(_ -> lots.add(new ArrayList<>()));
    for (Load load : loads) {
      if (load.commodity() != Load.UNTRADED) {
        Buyers buyers = new Buyers(load, stops);
        for (int ship = 0; ship < holds.size(); ship++) {
          for (CargoLot lot : wanted.get(ship).lots()) {
            if (lot.buyStop() == ABOARD_LANDING && lot.commodity() == load.commodity()) {
              buyers.sell(ship, lot.sellStop(), lot.scu());
            }
          }
        }
        buyers.sellRest();
        boolean share = flexible && buyers.compete();
        for (int ship = 0; ship < holds.size(); ship++) {
          lots.get(ship).addAll(buyers.lotsOf(ship));
          if (share && buyers.remaining(ship) > 0) {
            left.merge(load.commodity(), buyers.remaining(ship), Math::addExact);
            lots.get(ship)
                .add(
                    new CargoLot(
                        load.commodity(),
                        ABOARD_LANDING,
                        stops.size(),
                        buyers.remaining(ship),
                        load.price(),
                        load.price()));
          }
        }
      }
    }
    return new HeldCargo(
        Underway.NEXT_LANDING, lots.stream().map(CargoPlan::new).toList(), true, left);
  }

  /**
   * Returns the holds that fit some plans: what a plan leaves aboard takes its room, and what it
   * sells of it counts as bought from the purse.
   *
   * @param plans the cargo of each ship, that from aboard included
   * @return the hold and the cash of each ship
   */
  @NotNull
  @Unmodifiable
  List<CargoHold> holdsFor(@NotNull List<CargoPlan> plans) {
    return IntStream.range(0, holds.size())
        .mapToObj(ship -> holdFor(ship, plans.get(ship)))
        .toList();
  }

  @NotNull
  private CargoHold holdFor(int ship, @NotNull CargoPlan plan) {
    CargoHold hold = holds.get(ship);
    int aboard = loads.stream().mapToInt(load -> load.scuPerShip().get(ship)).sum();
    int sold = 0;
    long cost = 0;
    for (CargoLot lot : plan.lots()) {
      if (lot.buyStop() == ABOARD_LANDING) {
        sold += lot.scu();
        cost += lot.cost();
      }
    }
    Long cash = hold.capital();
    return new CargoHold(
        Math.max(hold.scu(), aboard) - aboard + sold,
        cash == null ? null : cash + cost,
        hold.closed(),
        hold.maxDistinctCommodities(),
        sold == aboard ? Set.of() : retained(ship, plan));
  }

  @NotNull
  private Set<Integer> retained(int ship, @NotNull CargoPlan plan) {
    Set<Integer> remaining = new HashSet<>();
    for (int index = 0; index < loads.size(); index++) {
      Load load = loads.get(index);
      int sold =
          plan.lots().stream()
              .filter(lot -> lot.buyStop() == ABOARD_LANDING && lot.commodity() == load.commodity())
              .mapToInt(CargoLot::scu)
              .sum();
      if (sold < load.scuPerShip().get(ship)) {
        // The market assigns non-negative numbers only to commodities it knows.
        remaining.add(load.commodity() == Load.UNTRADED ? -1 - index : load.commodity());
      }
    }
    return remaining;
  }

  /**
   * Bounds what the cargo aboard can earn at some stops.
   *
   * @param stops what each landing trades
   * @return hundredths of an aUEC no plan exceeds with it
   */
  long mostFrom(@NotNull List<StopOffers> stops) {
    long most = 0;
    for (Load load : loads) {
      long best = 0;
      for (StopOffers stop : stops) {
        best = Math.max(best, stop.priceFor(load.commodity()) - load.price());
      }
      most += best * load.scuPerShip().stream().mapToInt(Integer::intValue).sum();
    }
    return most;
  }

  /**
   * A commodity aboard.
   *
   * @param commodity its number, {@link #UNTRADED} when no stop ahead buys it
   * @param scuPerShip how much each ship has
   * @param price what an SCU cost
   */
  private record Load(int commodity, @NotNull @Unmodifiable List<Integer> scuPerShip, long price) {

    private static final int UNTRADED = -1;
  }

  /** Shares the demand for one commodity among the ships. */
  private final class Buyers {

    private final Load load;
    private final long[] price;
    private final int[] demandLeft;

    /** The SCU by ship and landing. */
    private final int[][] sold;

    private Buyers(@NotNull Load load, @NotNull List<StopOffers> stops) {
      this.load = load;
      this.price = stops.stream().mapToLong(stop -> stop.priceFor(load.commodity())).toArray();
      this.demandLeft = stops.stream().mapToInt(stop -> stop.demandFor(load.commodity())).toArray();
      this.sold = new int[holds.size()][stops.size()];
    }

    private void sell(int ship, int landing, int scu) {
      if (landing == ABOARD_LANDING || isClosed(ship, landing)) {
        return;
      }
      int left = remaining(ship);
      int amount = Math.min(Math.min(scu, left), demandLeft[landing]);
      sold[ship][landing] += amount;
      demandLeft[landing] -= amount;
    }

    private int remaining(int ship) {
      return load.scuPerShip().get(ship) - Arrays.stream(sold[ship]).sum();
    }

    private boolean compete() {
      return load.scuPerShip().stream().filter(amount -> amount > 0).count() > 1
          && IntStream.range(0, sold.length).anyMatch(ship -> remaining(ship) > 0)
          && IntStream.range(0, sold.length)
              .anyMatch(ship -> remaining(ship) < load.scuPerShip().get(ship));
    }

    private boolean isClosed(int ship, int landing) {
      return holds
          .get(ship)
          .closed()
          .contains(new CargoHold.ClosedTrade(load.commodity(), landing, TradeSide.SALE));
    }

    /** Sells what has no buyer yet, first for the ships that must not sell at the next landing. */
    private void sellRest() {
      Comparator<Integer> order =
          Comparator.comparing(ship -> !isClosed(ship, Underway.NEXT_LANDING));
      IntStream.range(0, sold.length)
          .boxed()
          .sorted(order)
          .forEach(ship ->
              IntStream.range(0, price.length)
                  .boxed()
                  .sorted(Comparator.comparingLong((Integer landing) -> -price[landing]))
                  .forEach(landing -> sell(ship, landing, load.scuPerShip().get(ship))));
    }

    @NotNull
    private List<CargoLot> lotsOf(int ship) {
      return IntStream.range(0, price.length)
          .filter(landing -> sold[ship][landing] > 0)
          .mapToObj(landing ->
              new CargoLot(
                  load.commodity(),
                  ABOARD_LANDING,
                  landing,
                  sold[ship][landing],
                  load.price(),
                  price[landing]))
          .toList();
    }
  }
}
