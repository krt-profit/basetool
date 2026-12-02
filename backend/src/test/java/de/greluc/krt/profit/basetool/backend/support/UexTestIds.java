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

package de.greluc.krt.profit.basetool.backend.support;

import java.util.UUID;

/**
 * Draws UEX ids for fixture rows in the shared test database, where a fixed id collides with the
 * unique UEX id columns of rows other test classes left behind.
 */
public final class UexTestIds {

  /** The size of the range the ids are drawn from. */
  private static final int RANGE = 1_000_000_000;

  /** The smallest id drawn, above every id a test spells out literally. */
  private static final int FLOOR = 100_000;

  /** Non-instantiable helper. */
  private UexTestIds() {}

  /**
   * Draws a UEX id from a random UUID's hash.
   *
   * @return an id of at least {@value #FLOOR}
   */
  public static int fresh() {
    return Math.floorMod(UUID.randomUUID().hashCode(), RANGE) + FLOOR;
  }
}
