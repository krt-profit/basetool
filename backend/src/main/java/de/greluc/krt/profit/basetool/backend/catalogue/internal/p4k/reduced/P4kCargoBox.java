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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The extents of a box in metres, smallest first: a cargo grid's interior or item size limit, or a
 * cargo item's occupancy (REQ-P4K-104). A container lies in a grid in any orientation, so boxes
 * compare extent by extent in this order.
 *
 * @param small the smallest extent
 * @param middle the middle extent
 * @param large the largest extent
 */
record P4kCargoBox(double small, double middle, double large) {

  /** The slack of a comparison in metres; p4kx writes the extents as 32-bit floats. */
  private static final double TOLERANCE = 1e-3;

  /** The axes of a vector in the reduced catalogue. */
  private static final String[] AXES = {"x", "y", "z"};

  /**
   * Checks the order of the extents.
   *
   * @param small the smallest extent
   * @param middle the middle extent
   * @param large the largest extent
   * @throws IllegalArgumentException when the extents are not in ascending order
   */
  P4kCargoBox {
    if (small > middle || middle > large) {
      throw new IllegalArgumentException(
          "Extents out of order: " + small + ", " + middle + ", " + large);
    }
  }

  /**
   * Reads a vector cell of the reduced catalogue ({@code {x, y, z}}, each a number cell).
   *
   * @param cell the vector's cell, or {@code null}
   * @return the box, or {@code null} when an axis is missing, unreadable or negative
   */
  @Nullable
  static P4kCargoBox read(@Nullable JsonNode cell) {
    JsonNode vector = P4kReducedCells.value(cell);
    double[] extents = new double[AXES.length];
    for (int axis = 0; axis < AXES.length; axis++) {
      Double extent = P4kReducedCells.number(vector.get(AXES[axis]));
      if (extent == null || extent < 0) {
        return null;
      }
      extents[axis] = extent;
    }
    Arrays.sort(extents);
    return new P4kCargoBox(extents[0], extents[1], extents[2]);
  }

  /**
   * Whether this box fits into another in some orientation.
   *
   * @param outer the other box
   * @return {@code true} when no extent exceeds the other's extent of the same rank by more than
   *     the tolerance
   */
  boolean fitsWithin(@NotNull P4kCargoBox outer) {
    return small <= outer.small + TOLERANCE
        && middle <= outer.middle + TOLERANCE
        && large <= outer.large + TOLERANCE;
  }
}
