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

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The rows of the UEX location tables with the starmap links their children can take over
 * (REQ-P4K-043).
 *
 * @param rows the rows of each table
 * @param links the linked starmap objects by kind and by star system and name, terminals left out
 *     and names that stand for two objects dropped
 */
record LinkedPlaces(
    @NotNull Map<StarmapPlaceKind, List<StarmapPlaceRow>> rows,
    @NotNull Map<StarmapPlaceKind, Map<String, UUID>> links) {

  /**
   * Reads every table once.
   *
   * @param placeRows reads the tables
   * @return the rows and links as stored
   */
  @NotNull
  static LinkedPlaces read(@NotNull StarmapPlaceRows placeRows) {
    Map<StarmapPlaceKind, List<StarmapPlaceRow>> rows = new EnumMap<>(StarmapPlaceKind.class);
    StarmapParentLinks<UUID> links = new StarmapParentLinks<>();
    for (StarmapPlaceKind kind : StarmapPlaceKind.values()) {
      List<StarmapPlaceRow> ofKind = placeRows.rows(kind);
      rows.put(kind, ofKind);
      if (kind != StarmapPlaceKind.TERMINAL) {
        ofKind.stream()
            .filter(row -> row.starmapObjectId() != null)
            .forEach(row -> links.put(row, row.starmapObjectId()));
      }
    }
    return new LinkedPlaces(rows, links.byKind());
  }

  /**
   * Returns the rows of one table.
   *
   * @param kind the table
   * @return its rows
   */
  @NotNull
  Collection<StarmapPlaceRow> of(@NotNull StarmapPlaceKind kind) {
    return rows.getOrDefault(kind, List.of());
  }

  /**
   * Finds the star systems UEX names for the places linked to each starmap object, terminals left
   * out.
   *
   * @return the names by object, in the order of the tables
   */
  @NotNull
  Map<UUID, List<String>> starSystemNamesByObject() {
    Map<UUID, List<String>> names = new HashMap<>();
    for (StarmapPlaceKind kind : StarmapPlaceKind.values()) {
      if (kind == StarmapPlaceKind.TERMINAL) {
        continue;
      }
      for (StarmapPlaceRow row : of(kind)) {
        if (row.starmapObjectId() != null && row.starSystem() != null) {
          names
              .computeIfAbsent(row.starmapObjectId(), _ -> new ArrayList<>())
              .add(row.starSystem());
        }
      }
    }
    return names;
  }
}
