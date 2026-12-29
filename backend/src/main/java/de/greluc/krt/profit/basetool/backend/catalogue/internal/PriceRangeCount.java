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

/** How many priced sides share one state of UEX's price range. */
interface PriceRangeCount {

  /**
   * Returns the side of the price.
   *
   * @return {@code buy} or {@code sell}
   */
  String getSide();

  /**
   * Returns the state of the range.
   *
   * @return {@code moved}, {@code flat}, {@code none} or {@code outdated}
   */
  String getState();

  /**
   * Returns the number of price sides.
   *
   * @return the number, above 0
   */
  long getSides();
}
