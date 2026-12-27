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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteTakenTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlanner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.HeldCargo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Plans the cargo of a stop order a member gives, whatever the request says about its stops
 * (REQ-TRADE-044, blocks 1 and 4). Serves one thread.
 */
public final class RouteEditor {

  private final RouteGround ground;
  private final StopOrder order;
  private final GivenOrders orders;
  private final BooleanSupplier stopped;
  private final CargoPlanner planner = new CargoPlanner();

  /**
   * Prepares the edits of a route.
   *
   * @param query the request
   * @param snapshot the data
   * @param legTimes the flight times of the request's ships
   * @param stops the terminals in flying order, without a round trip's return
   * @param stopped asked again and again; once it says yes, an answer may be cut short
   */
  public RouteEditor(
      @NotNull RouteQuery query,
      @NotNull RouteSnapshot snapshot,
      @NotNull LegTimes legTimes,
      @NotNull List<UUID> stops,
      @NotNull BooleanSupplier stopped) {
    this.stopped = stopped;
    this.ground = RouteGround.of(query.onStops(stops), snapshot, legTimes);
    this.order = ground.market().orderOf(stops);
    this.orders = new GivenOrders(ground, stopped);
  }

  /**
   * Plans the cargo anew.
   *
   * @return the route
   */
  @NotNull
  public RoutePlan replan() {
    return describe(orders.replan(order));
  }

  /**
   * Keeps of a route's cargo what still works.
   *
   * @param lots the cargo, at the landings of the new order, each bought before it is sold
   * @return the route
   */
  @NotNull
  public RoutePlan keep(@NotNull List<WantedLot> lots) {
    return describe(kept(lots));
  }

  /**
   * Plans the cargo from a landing on and leaves what is bought before.
   *
   * @param held the cargo so far
   * @return the route
   */
  @NotNull
  public RoutePlan holdBefore(@NotNull HeldLots held) {
    return describe(
        orders.beyond(order, HeldCargo.before(held.openFrom(), kept(held.lots()).plans())));
  }

  /**
   * Tells whether some cargo still finds both of its offers, whatever it would earn.
   *
   * @param lot the cargo
   * @return {@code false} when it can no longer be bought there or sold there
   */
  public boolean isOffered(@NotNull WantedLot lot) {
    return ground.market().commodityNumber(lot.commodityId()).stream()
        .anyMatch(commodity ->
            (ground.clock().isAboard(order, lot.buyStop())
                    || stopAt(lot.buyStop()).purchases().containsKey(commodity))
                && stopAt(lot.sellStop()).sales().containsKey(commodity));
  }

  /**
   * Lists what else a stop can load for a later one while a route's cargo stays.
   *
   * @param lots the cargo
   * @param stop the landing to load at
   * @return the trades, the one that adds most first
   */
  @NotNull
  @Unmodifiable
  public List<ExtraTrade> alternatives(@NotNull List<WantedLot> lots, int stop) {
    List<CargoPlan> kept = kept(lots).plans();
    return planner
        .alternatives(
            ground.evaluator().offersAlong(order),
            ground.evaluator().holdsFor(kept),
            kept,
            stop,
            stopped)
        .stream()
        .map(lot ->
            new ExtraTrade(
                ground.market().commodities().get(lot.commodity()).id(),
                lot.buyStop(),
                lot.sellStop(),
                lot.scu(),
                lot.purchasePrice(),
                lot.salePrice()))
        .sorted(
            Comparator.comparingLong(ExtraTrade::profit)
                .reversed()
                .thenComparing(ExtraTrade::commodityId)
                .thenComparingInt(ExtraTrade::sellStop))
        .toList();
  }

  /**
   * Adds trades to a route whose cargo stays.
   *
   * @param lots the cargo
   * @param taken the trades to add
   * @return the route, or nothing when one of them no longer fits in full
   */
  @NotNull
  public Optional<RoutePlan> add(
      @NotNull List<WantedLot> lots, @NotNull List<RouteTakenTrade> taken) {
    List<CargoLot> added = new ArrayList<>();
    for (RouteTakenTrade trade : taken) {
      OptionalInt commodity = ground.market().commodityNumber(trade.commodityId());
      if (commodity.isEmpty()) {
        return Optional.empty();
      }
      added.add(
          new CargoLot(commodity.getAsInt(), trade.buyStop(), trade.sellStop(), trade.scu(), 0, 0));
    }
    List<CargoPlan> kept = kept(lots).plans();
    return planner
        .add(ground.evaluator().offersAlong(order), ground.evaluator().holdsFor(kept), kept, added)
        .map(plans -> describe(orders.route(order, plans)));
  }

  @NotNull
  private StopCandidate stopAt(int landing) {
    return ground.market().stops().get(ground.clock().stopAt(order, landing));
  }

  @NotNull
  private EvaluatedRoute kept(@NotNull List<WantedLot> lots) {
    return orders.keep(order, ground.market().cargoOf(lots, ground.evaluator().holds().size()));
  }

  @NotNull
  private RoutePlan describe(@NotNull EvaluatedRoute route) {
    return ground.plans().describe(route);
  }
}
