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

package de.greluc.krt.profit.basetool.backend.blueprint.internal.quality;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One quality range of a modifier: from quality {@code a} to {@code b} its value runs from {@code
 * start} to {@code end} (p4kx formula version 1, "Modifier inputs"). Every part may be unstated.
 *
 * @param a the lower quality bound, a signed decimal
 * @param b the upper quality bound, a signed decimal
 * @param start the value at {@code a}
 * @param end the value at {@code b}
 */
public record CurveSegment(
    @Nullable Double a, @Nullable Double b, @Nullable Double start, @Nullable Double end) {

  /**
   * Builds a segment from the endpoints as the catalogue writes them, recovering each authored
   * Single endpoint (REQ-INV-074).
   *
   * @param a the lower quality bound
   * @param b the upper quality bound
   * @param start the value at {@code a} as written
   * @param end the value at {@code b} as written
   * @return the segment with recovered endpoints
   */
  @NotNull
  public static CurveSegment authored(
      @Nullable Double a, @Nullable Double b, @Nullable Double start, @Nullable Double end) {
    return new CurveSegment(a, b, authoredEndpoint(start), authoredEndpoint(end));
  }

  /**
   * Recovers the binary64 value of an authored endpoint. The catalogue writes a Single endpoint as
   * its shortest decimal, so a fraction is narrowed to binary32 and promoted again; an integral
   * endpoint is an exact authored integer and stays as it is.
   *
   * @param value the endpoint as written
   * @return the recovered endpoint, or {@code null} when unstated
   */
  @Contract("null -> null; !null -> !null")
  @Nullable
  static Double authoredEndpoint(@Nullable Double value) {
    if (value == null || !Double.isFinite(value) || value == Math.rint(value)) {
      return value;
    }
    return (double) value.floatValue();
  }

  /**
   * Tests whether both quality bounds are stated.
   *
   * @return {@code true} when {@code a} and {@code b} are stated
   */
  boolean hasBounds() {
    return a != null && b != null;
  }
}
