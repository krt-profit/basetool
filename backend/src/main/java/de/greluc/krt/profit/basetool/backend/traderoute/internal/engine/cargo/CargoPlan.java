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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The cargo of one ship along a fixed stop order.
 *
 * @param lots what is bought where and sold where
 */
public record CargoPlan(@NotNull @Unmodifiable List<CargoLot> lots) {

  /** A ship that trades nothing. */
  public static final CargoPlan EMPTY = new CargoPlan(List.of());

  /** Copies the lots. */
  public CargoPlan {
    lots = List.copyOf(lots);
  }

  /**
   * Returns what the ship earns.
   *
   * @return hundredths of an aUEC
   */
  public long profit() {
    return lots.stream().mapToLong(CargoLot::profit).sum();
  }

  /**
   * Returns the cash the ship needs at the start to pay every purchase. It sells at a stop before
   * it buys there (REQ-TRADE-022).
   *
   * @return hundredths of an aUEC
   */
  public long peakOutlay() {
    long peak = 0;
    for (CargoLot last : lots) {
      peak = Math.max(peak, outlayAt(last.buyStop()));
    }
    return peak;
  }

  private long outlayAt(int stop) {
    long outlay = 0;
    for (CargoLot lot : lots) {
      if (lot.buyStop() <= stop) {
        outlay += lot.cost();
      }
      if (lot.sellStop() <= stop) {
        outlay -= lot.revenue();
      }
    }
    return outlay;
  }
}
