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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDefaultMounts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kVehicleMounts;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads an item's {@code defaultMountEditability} cell (REQ-P4K-084): the editable and uneditable
 * mounts of each {@code byVehicle[]} row, and the count fields of the value p4kx 0.5.1 does not
 * define.
 */
final class P4kReducedDefaultMounts {

  /** The per-vehicle breakdown of the value. */
  private static final String BY_VEHICLE = "byVehicle";

  /** The vehicle GUID of a breakdown row. */
  private static final String VEHICLE_GUID = "vehicleGuid";

  /** The mounts on a port flagged editable. */
  private static final String EDITABLE = "editable";

  /** The mounts on a port flagged uneditable. */
  private static final String UNEDITABLE = "uneditable";

  /**
   * The fields of the value p4kx 0.5.1 defines: the flag states, the swap-only count, the vehicle
   * count and the breakdown. Every other field counting a mount is an unknown state.
   */
  private static final Set<String> KNOWN_FIELDS =
      Set.of(
          EDITABLE,
          UNEDITABLE,
          "presentUnmarked",
          "absentFlags",
          "nullFlags",
          "conflicting",
          "unreadableFlags",
          "swapOnly",
          "vehicleRecordCount",
          BY_VEHICLE);

  /** Non-instantiable holder of static helpers. */
  private P4kReducedDefaultMounts() {}

  /**
   * Reads the cell.
   *
   * @param cell the {@value P4kDefaultMounts#FIELD} cell, or {@code null}
   * @return the mounts, unreadable when the row lacks the cell, the cell or one below it cannot be
   *     read, a count is no natural number or a vehicle has no GUID, which leaves no vehicle its
   *     place; or {@code null} when the catalogue states that there are none
   */
  @Nullable
  static P4kDefaultMounts read(@Nullable JsonNode cell) {
    JsonNode value = P4kReducedCells.value(cell);
    if (P4kReducedCells.gap(cell) == P4kGap.UNSTATED) {
      return null;
    }
    P4kReducedEntry mounts = P4kReducedEntry.of(value);
    List<P4kVehicleMounts> vehicles =
        mounts.list(
            BY_VEHICLE,
            row ->
                new P4kVehicleMounts(
                    row.sourced(VEHICLE_GUID, P4kReducedCells::sourcedGuid).value(),
                    count(row, EDITABLE),
                    count(row, UNEDITABLE)));
    Set<String> unknownStates = new HashSet<>();
    for (Map.Entry<String, JsonNode> field : value.properties()) {
      if (!KNOWN_FIELDS.contains(field.getKey()) && count(field.getValue()) > 0) {
        unknownStates.add(field.getKey());
      }
    }
    boolean placed = vehicles.stream().allMatch(vehicle -> vehicle.vehicleGuid() != null);
    return new P4kDefaultMounts(
        placed ? vehicles : List.of(),
        unknownStates,
        !value.isObject()
            || !placed
            || mounts.gap() != null
            || !P4kReducedCells.unreadable(cell, P4kDefaultMounts.FIELD).isEmpty(),
        P4kReducedCells.strictest(cell));
  }

  private static int count(@NotNull P4kReducedEntry row, @NotNull String field) {
    Integer count =
        row.sourced(
                field,
                node ->
                    P4kReducedCells.sourcedInteger(node).map(mounts -> mounts < 0 ? null : mounts))
            .value();
    return count == null ? 0 : count;
  }

  /**
   * Reads a mount count.
   *
   * @param node the count, or {@code null}
   * @return the count; {@code 0} when it is absent, negative or no whole number that fits an {@code
   *     int}
   */
  private static int count(@Nullable JsonNode node) {
    Integer count = P4kReducedCells.integer(node);
    return count == null ? 0 : Math.max(0, count);
  }
}
