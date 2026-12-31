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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a cargo program decides.
 *
 * @param stops how many stops the route has
 * @param holds the ships
 * @param paths what can be bought and sold, in buying order
 * @param most the most SCU a ship may take of a path, by ship and path
 * @param settled the cargo of each ship that is part of the plan already
 * @param openFrom the first stop at which something is bought; what a path buys earlier is aboard
 * @param aboard the cargo that has to be sold on one of its paths
 */
record CargoChoice(
    int stops,
    @NotNull @Unmodifiable List<CargoHold> holds,
    @NotNull @Unmodifiable List<TradePath> paths,
    @NotNull @Unmodifiable List<List<Integer>> most,
    @NotNull @Unmodifiable List<CargoPlan> settled,
    int openFrom,
    @NotNull @Unmodifiable List<Aboard> aboard) {

  /** Copies the lists. */
  CargoChoice {
    holds = List.copyOf(holds);
    paths = List.copyOf(paths);
    most = List.copyOf(most);
    settled = List.copyOf(settled);
    aboard = List.copyOf(aboard);
  }

  /**
   * Opens every trade of a route.
   *
   * @param stops what each stop trades, in flying order
   * @param holds the ships
   * @return the choice
   */
  @NotNull
  static CargoChoice free(@NotNull List<StopOffers> stops, @NotNull List<CargoHold> holds) {
    return beside(stops, holds, Collections.nCopies(holds.size(), CargoPlan.EMPTY));
  }

  /**
   * Opens every trade of a route beside a plan that stays as it is.
   *
   * @param stops what each stop trades, in flying order
   * @param holds the ships
   * @param plans the cargo of each ship
   * @return the choice
   */
  @NotNull
  static CargoChoice beside(
      @NotNull List<StopOffers> stops,
      @NotNull List<CargoHold> holds,
      @NotNull List<CargoPlan> plans) {
    List<TradePath> paths = TradePath.along(stops);
    return new CargoChoice(
        stops.size(), holds, paths, wholeHolds(holds, paths), plans, 0, List.of());
  }

  @NotNull
  CargoChoice selected(@NotNull List<TradePath> selected) {
    return new CargoChoice(
        stops, holds, selected, wholeHolds(holds, selected), settled, 0, List.of());
  }

  /**
   * Opens only the trades some plans have, each up to what a ship carries of it there.
   *
   * @param stops what each stop trades now, in flying order
   * @param holds the ships
   * @param plans the wanted cargo of each ship
   * @param held the cargo that stays as it is; what the plans buy before it opens is not looked at
   * @return the choice; a trade the stops no longer offer is not part of it
   */
  @NotNull
  static CargoChoice within(
      @NotNull List<StopOffers> stops,
      @NotNull List<CargoHold> holds,
      @NotNull List<CargoPlan> plans,
      @NotNull HeldCargo held) {
    List<TradePath> paths =
        plans.stream()
            .flatMap(plan -> plan.lots().stream())
            .filter(lot -> lot.buyStop() >= held.openFrom())
            .flatMap(lot -> TradePath.like(lot, stops).stream())
            .distinct()
            .sorted(TradePath.FLYING_ORDER)
            .toList();
    List<List<Integer>> most =
        IntStream.range(0, holds.size())
            .mapToObj(ship ->
                paths.stream()
                    .map(path ->
                        Math.min(
                            holds.get(ship).mostOf(path),
                            plans.get(ship).lots().stream()
                                .filter(path::carries)
                                .mapToInt(CargoLot::scu)
                                .sum()))
                    .toList())
            .toList();
    return new CargoChoice(
        stops.size(), holds, paths, most, held.ships(), held.openFrom(), List.of());
  }

  /**
   * Opens every trade from a stop on and the sale of what is aboard there.
   *
   * @param stops what each stop trades, in flying order
   * @param holds the ships
   * @param held the cargo bought before
   * @return the choice
   */
  @NotNull
  static CargoChoice beyond(
      @NotNull List<StopOffers> stops, @NotNull List<CargoHold> holds, @NotNull HeldCargo held) {
    Map<TradePath.Side, CargoLot> kinds = new LinkedHashMap<>();
    held.ships().stream()
        .flatMap(plan -> plan.lots().stream())
        .filter(held::isOpen)
        .sorted(Comparator.comparingInt(CargoLot::buyStop).thenComparingInt(CargoLot::commodity))
        .forEach(lot -> kinds.putIfAbsent(TradePath.purchaseOf(lot), lot));
    List<TradePath> paths = new ArrayList<>();
    List<Aboard> aboard = new ArrayList<>();
    kinds.forEach((purchase, lot) -> {
      int firstPath = paths.size();
      paths.addAll(TradePath.fromAboard(lot, stops, held.openFrom()));
      // The zero-margin path reserves space on the same ship to the end of the route.
      Integer remaining = held.retained().get(lot.commodity());
      if (remaining != null) {
        paths.add(TradePath.retained(lot, stops.size(), remaining));
      }
      aboard.add(
          new Aboard(
              firstPath,
              paths.size(),
              remaining != null,
              held.ships().stream().map(plan -> scuOf(plan, purchase, held)).toList()));
    });
    TradePath.along(stops).stream()
        .filter(path -> path.buyStop() >= held.openFrom())
        .forEach(paths::add);
    return new CargoChoice(
        held.retained().isEmpty() ? stops.size() : stops.size() + 1,
        holds,
        paths,
        wholeHolds(holds, paths),
        held.ships().stream()
            .map(plan ->
                new CargoPlan(plan.lots().stream().filter(lot -> !held.isOpen(lot)).toList()))
            .toList(),
        held.openFrom(),
        aboard);
  }

  private static int scuOf(
      @NotNull CargoPlan plan, @NotNull TradePath.Side purchase, @NotNull HeldCargo held) {
    return plan.lots().stream()
        .filter(held::isOpen)
        .filter(lot -> TradePath.purchaseOf(lot).equals(purchase))
        .mapToInt(CargoLot::scu)
        .sum();
  }

  @NotNull
  private static List<List<Integer>> wholeHolds(
      @NotNull List<CargoHold> holds, @NotNull List<TradePath> paths) {
    return holds.stream().map(hold -> paths.stream().map(hold::mostOf).toList()).toList();
  }

  /** Returns the first path that does not start with cargo aboard. */
  int firstOpenPath() {
    return aboard.isEmpty() ? 0 : aboard.getLast().endPath();
  }

  /**
   * Returns what an SCU of a path counts for. A wanted trade that no longer earns anything still
   * counts a little, so that it is kept while there is room.
   */
  long worth(@NotNull TradePath path) {
    return path.buyStop() < openFrom ? path.margin() : Math.max(1, path.margin());
  }

  /**
   * Cargo every ship has to sell.
   *
   * @param firstPath the first of its paths
   * @param endPath the path after its last one
   * @param partial whether some units have to remain aboard
   * @param scu how much of it each ship has
   */
  record Aboard(
      int firstPath, int endPath, boolean partial, @NotNull @Unmodifiable List<Integer> scu) {

    /** Copies the list. */
    Aboard {
      scu = List.copyOf(scu);
    }
  }
}
