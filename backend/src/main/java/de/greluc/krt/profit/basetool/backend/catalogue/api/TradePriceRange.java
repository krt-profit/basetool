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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.math.BigDecimal;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Between which prices one commodity moved at one terminal since the last patch, at most a month
 * back. A hint for the member; nothing is computed from it (REQ-TRADE-199).
 *
 * @param terminalId the terminal
 * @param commodityId the commodity
 * @param buy the range where the member buys
 * @param sell the range where the member sells
 * @param beforePatch whether the last report is from an earlier game version than the live one
 */
public record TradePriceRange(
    @NotNull UUID terminalId,
    @NotNull UUID commodityId,
    @NotNull Side buy,
    @NotNull Side sell,
    boolean beforePatch) {

  /** What is known about the prices of one side. */
  public enum State {
    /** Different prices were reported. */
    MOVED,
    /** Several reports named the same price. */
    UNMOVED,
    /** Too little is known to tell. */
    UNKNOWN
  }

  /**
   * The range of one side.
   *
   * @param state what is known
   * @param low the lowest price in aUEC per SCU, {@code null} while the state is unknown
   * @param high the highest price in aUEC per SCU, {@code null} while the state is unknown
   */
  public record Side(@NotNull State state, @Nullable BigDecimal low, @Nullable BigDecimal high) {

    /** The side about which too little is known. */
    public static final Side UNKNOWN = new Side(State.UNKNOWN, null, null);
  }
}
