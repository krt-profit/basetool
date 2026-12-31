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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/** Commodity slots used over the half-open interval from purchase to sale. */
final class CargoKinds {

  private final int limit;
  private final List<Set<Integer>> aboard;

  CargoKinds(@NotNull CargoHold hold, int legs) {
    this.limit = hold.maxDistinctCommodities();
    this.aboard = new ArrayList<>();
    if (limit > 0) {
      for (int leg = 0; leg < legs; leg++) {
        aboard.add(new HashSet<>(hold.retained()));
      }
    }
  }

  static boolean fits(@NotNull CargoHold hold, @NotNull CargoPlan plan) {
    if (hold.maxDistinctCommodities() == 0
        || plan.lots().size() + hold.retained().size() <= hold.maxDistinctCommodities()) {
      return true;
    }
    int legs = plan.lots().stream().mapToInt(CargoLot::sellStop).max().orElse(0);
    CargoKinds kinds = new CargoKinds(hold, legs);
    for (CargoLot lot : plan.lots()) {
      if (!kinds.allows(lot.commodity(), lot.buyStop(), lot.sellStop())) {
        return false;
      }
      kinds.load(lot.commodity(), lot.buyStop(), lot.sellStop());
    }
    return true;
  }

  boolean allows(int commodity, int buy, int sell) {
    for (int leg = buy; limit > 0 && leg < sell; leg++) {
      if (remaining(leg) == 0 && !contains(leg, commodity)) {
        return false;
      }
    }
    return true;
  }

  void load(int commodity, int buy, int sell) {
    for (int leg = buy; limit > 0 && leg < sell; leg++) {
      aboard.get(leg).add(commodity);
    }
  }

  boolean contains(int leg, int commodity) {
    return aboard.get(leg).contains(commodity);
  }

  int remaining(int leg) {
    return Math.max(0, limit - aboard.get(leg).size());
  }
}
