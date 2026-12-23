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
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Divides the cargo of one common hold among the ships of a convoy by their capacity
 * (REQ-TRADE-038). Every SCU finds a place: lots are taken in buying order, and what a ship has
 * free at a stop only grows on the legs after it.
 */
public final class PooledCargo {

  private final List<CargoHold> holds;
  private final long capacity;
  private final List<List<CargoLot>> lots = new ArrayList<>();
  private final long[] profits;

  private PooledCargo(@NotNull List<CargoHold> holds) {
    this.holds = holds;
    this.capacity = holds.stream().mapToLong(CargoHold::scu).sum();
    this.profits = new long[holds.size()];
    holds.forEach(_ -> lots.add(new ArrayList<>()));
  }

  /**
   * Joins the holds and the cash of a convoy.
   *
   * @param holds the hold and cash of each ship
   * @return one hold, without a limit of its cash when some ship has none
   */
  @NotNull
  public static CargoHold pool(@NotNull List<CargoHold> holds) {
    int scu = holds.stream().mapToInt(CargoHold::scu).sum();
    boolean unlimited = holds.stream().anyMatch(hold -> hold.capital() == null);
    return new CargoHold(
        scu,
        unlimited ? null : holds.stream().map(CargoHold::capital).mapToLong(Long::longValue).sum());
  }

  /**
   * Divides a plan. The ships' cash is not looked at.
   *
   * @param plan the cargo of the common hold
   * @param holds the hold of each ship
   * @return the cargo of each ship
   */
  @NotNull
  @Unmodifiable
  public static List<CargoPlan> divide(@NotNull CargoPlan plan, @NotNull List<CargoHold> holds) {
    if (holds.size() == 1) {
      return List.of(plan);
    }
    PooledCargo pooled = new PooledCargo(holds);
    plan.lots().stream()
        .sorted(Comparator.comparingInt(CargoLot::buyStop).thenComparingInt(CargoLot::sellStop))
        .forEach(pooled::divide);
    return pooled.lots.stream().map(CargoPlan::new).toList();
  }

  /** Gives each ship its share of a lot, and the rest to the ship that earned least so far. */
  private void divide(@NotNull CargoLot lot) {
    int[] parts = new int[holds.size()];
    int left = lot.scu();
    for (int ship = 0; ship < parts.length; ship++) {
      long share = (long) lot.scu() * holds.get(ship).scu() / capacity;
      parts[ship] = Math.min((int) share, free(ship, lot.buyStop()));
      left -= parts[ship];
    }
    long margin = lot.salePrice() - lot.purchasePrice();
    while (left > 0) {
      int poorest =
          IntStream.range(0, parts.length)
              .filter(ship -> parts[ship] < free(ship, lot.buyStop()))
              .boxed()
              .min(
                  Comparator.comparingDouble(ship ->
                      (double) (profits[ship] + parts[ship] * margin) / holds.get(ship).scu()))
              .orElseThrow();
      parts[poorest]++;
      left--;
    }
    for (int ship = 0; ship < parts.length; ship++) {
      if (parts[ship] > 0) {
        lots.get(ship)
            .add(
                new CargoLot(
                    lot.commodity(),
                    lot.buyStop(),
                    lot.sellStop(),
                    parts[ship],
                    lot.purchasePrice(),
                    lot.salePrice()));
        profits[ship] += parts[ship] * margin;
      }
    }
  }

  private int free(int ship, int stop) {
    return holds.get(ship).scu()
        - lots.get(ship).stream()
            .filter(lot -> lot.sellStop() > stop)
            .mapToInt(CargoLot::scu)
            .sum();
  }
}
