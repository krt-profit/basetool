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

import java.util.List;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Cargo of a route that a further plan does not touch (REQ-TRADE-044): everything bought before a
 * stop. A lot sold before that stop is done; the others are aboard there, all of them are sold, and
 * only where is open.
 *
 * @param openFrom the first stop at which the further plan may buy, counted from zero
 * @param ships what each ship bought before that stop and where it was to be sold
 * @param movable whether a lot aboard may be sold at another stop than it was to be
 */
public record HeldCargo(
    int openFrom, @NotNull @Unmodifiable List<CargoPlan> ships, boolean movable) {

  /** Copies the plans. */
  public HeldCargo {
    ships = List.copyOf(ships);
  }

  /**
   * Holds everything a plan buys before a stop.
   *
   * @param openFrom the first stop at which a further plan may buy
   * @param plans the cargo of each ship
   * @return the held part
   */
  @NotNull
  public static HeldCargo before(int openFrom, @NotNull List<CargoPlan> plans) {
    return new HeldCargo(
        openFrom,
        plans.stream()
            .map(plan ->
                new CargoPlan(
                    plan.lots().stream().filter(lot -> lot.buyStop() < openFrom).toList()))
            .toList(),
        true);
  }

  /**
   * Fixes where every lot is sold.
   *
   * @return the same cargo with every lot sold where it was to be
   */
  @NotNull
  public HeldCargo asPlanned() {
    return new HeldCargo(openFrom, ships, false);
  }

  /** Whether a lot still has to find its buyer. */
  boolean isOpen(@NotNull CargoLot lot) {
    return movable && lot.sellStop() >= openFrom;
  }

  /** Whether some plans sell everything held. */
  boolean isSoldBy(@NotNull List<CargoPlan> plans) {
    return IntStream.range(0, ships.size())
        .allMatch(ship -> boughtBefore(plans.get(ship)) == boughtBefore(ships.get(ship)));
  }

  private int boughtBefore(@NotNull CargoPlan plan) {
    return plan.lots().stream()
        .filter(lot -> lot.buyStop() < openFrom)
        .mapToInt(CargoLot::scu)
        .sum();
  }
}
