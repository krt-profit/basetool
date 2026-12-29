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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutBand;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutRow;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Names slots with the slots above them, so a name says where it stands outside the table. */
final class SlotTrails {

  /** Stands between the names of a slot and of the one below it. */
  static final String BELOW = " › ";

  private SlotTrails() {}

  /**
   * Lists the rows of the table, each run as its single slots.
   *
   * @param bands the slot table
   * @return the rows by their trail of names, in the order of the table
   */
  static @NotNull @Unmodifiable List<Named> of(@NotNull List<LoadoutBand> bands) {
    List<Named> named = new ArrayList<>();
    for (LoadoutBand band : bands) {
      List<String> above = new ArrayList<>();
      band.rows().stream()
          .flatMap(row -> row.members().isEmpty() ? Stream.of(row) : row.members().stream())
          .forEach(row -> {
            above.subList(Math.min(row.depth(), above.size()), above.size()).clear();
            above.add(row.name());
            named.add(new Named(row, String.join(BELOW, above)));
          });
    }
    return List.copyOf(named);
  }

  /**
   * Names the slots by their path.
   *
   * @param bands the slot table
   * @return the trail of names by path
   */
  static @NotNull @Unmodifiable Map<String, String> byPath(@NotNull List<LoadoutBand> bands) {
    Map<String, String> byPath = new LinkedHashMap<>();
    of(bands).forEach(named -> byPath.put(named.row().slot().path(), named.name()));
    return Collections.unmodifiableMap(byPath);
  }

  /**
   * A row with the names down to it.
   *
   * @param row the row
   * @param name the names from its topmost slot to its own
   */
  record Named(@NotNull LoadoutRow row, @NotNull String name) {}
}
