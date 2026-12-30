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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A trade that can join a route whose other cargo stays (REQ-TRADE-060).
 *
 * @param commodityId the commodity
 * @param cautious the cargo of all ships together with the safety margin
 * @param expected the same cargo at the expected prices
 */
public record ExtraTrade(
    @NotNull UUID commodityId, @NotNull CargoLot cautious, @NotNull CargoLot expected) {

  /**
   * Returns the landing it is bought at.
   *
   * @return its number, counted from zero in flying order
   */
  public int buyStop() {
    return expected.buyStop();
  }

  /**
   * Returns the landing it is sold at.
   *
   * @return its number, counted from zero in flying order
   */
  public int sellStop() {
    return expected.sellStop();
  }
}
