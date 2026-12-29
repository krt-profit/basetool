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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.math.BigDecimal;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** The last known prices of a commodity at a terminal. */
interface LastPriceRow {

  /**
   * Returns the price row.
   *
   * @return its id
   */
  UUID getPriceId();

  /**
   * Returns the commodity.
   *
   * @return its id
   */
  UUID getCommodityId();

  /**
   * Returns the last known price where the member buys.
   *
   * @return the price, or {@code null} when the terminal does not sell the commodity
   */
  @Nullable
  BigDecimal getPriceBuy();

  /**
   * Returns the last known price where the member sells.
   *
   * @return the price, or {@code null} when the terminal does not buy the commodity
   */
  @Nullable
  BigDecimal getPriceSell();
}
