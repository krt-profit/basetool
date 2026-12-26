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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Multiplies the quantities of the catalogue in decimal arithmetic. */
public final class P4kQuantities {

  private static final BigDecimal LARGEST_UNITS = BigDecimal.valueOf(Integer.MAX_VALUE);

  /** Non-instantiable holder of static helpers. */
  private P4kQuantities() {}

  /**
   * Multiplies two finite values exactly, so {@code 2 x 1.15} is {@code 2.3}.
   *
   * @param value the value
   * @param factor the factor
   * @return the product, or {@code null} beyond the range of a {@code double}
   */
  @Nullable
  public static Double product(double value, double factor) {
    double product = exact(value, factor).doubleValue();
    return Double.isFinite(product) ? product : null;
  }

  /**
   * Multiplies a number of units, rounding half up to whole units.
   *
   * @param units the units
   * @param factor the factor, a finite value
   * @return the whole units, or {@code null} beyond the range of an {@code int}
   */
  @Nullable
  public static Integer units(int units, double factor) {
    BigDecimal whole = exact(units, factor).setScale(0, RoundingMode.HALF_UP);
    return whole.abs().compareTo(LARGEST_UNITS) > 0 ? null : whole.intValueExact();
  }

  @NotNull
  private static BigDecimal exact(double value, double factor) {
    return BigDecimal.valueOf(value).multiply(BigDecimal.valueOf(factor));
  }
}
