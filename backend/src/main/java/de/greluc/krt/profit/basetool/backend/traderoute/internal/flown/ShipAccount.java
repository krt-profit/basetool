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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flown;

import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What one ship earned and has aboard. Amounts are hundredths of an aUEC.
 *
 * @param earned its ticked sales
 * @param planned its sales still to come
 * @param cash what its purchases and sales changed of its cash
 * @param peakOutlay the starting cash needed to cover every purchase after the sales at its stop
 * @param aboard what it carries, by commodity
 */
public record ShipAccount(
    @NotNull Sales earned,
    @NotNull Sales planned,
    long cash,
    long peakOutlay,
    @NotNull @Unmodifiable Map<UUID, Stock> aboard) {

  /** Copies the map. */
  public ShipAccount {
    aboard = Map.copyOf(aboard);
  }

  /**
   * Some sales.
   *
   * @param revenue what was received
   * @param cost what the sold cargo had cost
   */
  public record Sales(long revenue, long cost) {

    static final Sales NONE = new Sales(0, 0);

    /**
     * Returns the margin.
     *
     * @return the revenue less the cost
     */
    public long profit() {
      return revenue - cost;
    }

    @NotNull
    Sales plus(@NotNull Sales more) {
      return new Sales(revenue + more.revenue, cost + more.cost);
    }
  }

  /**
   * Some cargo of one commodity.
   *
   * @param scu how much
   * @param cost what it cost in all
   */
  public record Stock(int scu, long cost) {

    static final Stock NONE = new Stock(0, 0);

    @NotNull
    Stock plus(int more, long price) {
      return new Stock(scu + more, cost + more * price);
    }

    /**
     * Returns what a part of it cost; the whole costs all of it, so nothing is lost to rounding.
     */
    long costOf(int part) {
      return part == 0 ? 0 : cost / scu * part + cost % scu * part / scu;
    }

    @NotNull
    Stock minus(int part) {
      return new Stock(scu - part, cost - costOf(part));
    }
  }
}
