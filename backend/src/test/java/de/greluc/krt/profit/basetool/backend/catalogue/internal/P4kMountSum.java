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

import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import tools.jackson.core.JsonPointer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** The mounts of a vehicle that the rows of {@code byVehicle[]} state together (REQ-P4K-084). */
final class P4kMountSum {

  /** The field naming the vehicle of a row. */
  private static final String VEHICLE = "vehicleGuid";

  /** Non-instantiable holder of static helpers. */
  private P4kMountSum() {}

  /**
   * Adds up what the other rows of a vehicle state in the field of one of its rows.
   *
   * @param root the valid catalogue
   * @param count the count of one row
   * @return the sum of the others as the database prints it, {@code 0} without another row
   */
  @NotNull
  static String without(@NotNull ObjectNode root, @NotNull JsonPointer count) {
    JsonPointer place = Objects.requireNonNull(count.head());
    String field = count.last().getMatchingProperty();
    JsonNode left = root.at(place);
    String vehicle = P4kReducedRecords.text(left, VEHICLE);
    int sum =
        root.at(Objects.requireNonNull(place.head()))
            .valueStream()
            .filter(row -> row != left)
            .filter(row -> Objects.equals(vehicle, P4kReducedRecords.text(row, VEHICLE)))
            .mapToInt(
                row -> Objects.requireNonNull(P4kReducedRecords.value(row.get(field))).intValue())
            .sum();
    return Integer.toString(sum);
  }
}
