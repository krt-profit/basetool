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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoLot;
import java.util.Collection;
import org.jetbrains.annotations.NotNull;

/**
 * What one ship of a route earns, in hundredths of an aUEC (REQ-TRADE-038).
 *
 * @param capital the cash it needs at the start, with the safety margin
 * @param cautious what it earns with the safety margin
 * @param expected what it earns at the expected prices
 */
public record ShipResult(long capital, @NotNull Earnings cautious, @NotNull Earnings expected) {

  /**
   * What some cargo earns, in hundredths of an aUEC.
   *
   * @param revenue what it sells for
   * @param profit what is left after its purchases
   */
  public record Earnings(long revenue, long profit) {

    @NotNull
    static Earnings of(@NotNull Collection<CargoLot> lots) {
      return new Earnings(
          lots.stream().mapToLong(CargoLot::revenue).sum(),
          lots.stream().mapToLong(CargoLot::profit).sum());
    }
  }
}
