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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortPath;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The full place of a ship's loadout port, by which a cargo mount and a facility placement name the
 * same port (REQ-P4K-104).
 *
 * @param shipRecordIndex the record index of the ship
 * @param loadoutRecordIndex the record index of the loadout
 * @param port the port's place in the loadout
 */
record P4kReducedPortPosition(
    long shipRecordIndex, long loadoutRecordIndex, @NotNull P4kPortPath port) {

  /**
   * Reads a position cell.
   *
   * @param shipRecordIndex the record index of the ship, or {@code null}
   * @param cell the cell holding {@code loadoutRecordIndex} and {@code portOrdinals}, or {@code
   *     null}
   * @return the position, or {@code null} when one part of it is missing or unreadable
   */
  @Nullable
  static P4kReducedPortPosition read(@Nullable Long shipRecordIndex, @Nullable JsonNode cell) {
    Long loadout = P4kReducedCells.whole(P4kReducedCells.child(cell, "loadoutRecordIndex"));
    List<Integer> ordinals = new ArrayList<>();
    for (JsonNode ordinal : P4kReducedCells.list(P4kReducedCells.child(cell, "portOrdinals"))) {
      Integer place = P4kReducedCells.integer(ordinal);
      if (place == null) {
        return null;
      }
      ordinals.add(place);
    }
    return shipRecordIndex == null || loadout == null || ordinals.isEmpty()
        ? null
        : new P4kReducedPortPosition(shipRecordIndex, loadout, new P4kPortPath(ordinals));
  }

  /**
   * Whether a cell states a place nobody can read.
   *
   * @param cell the cell {@link #read} takes, or {@code null}
   * @return {@code false} for a place that can be read and for one the row lacks or leaves out
   */
  static boolean isUnreadable(@Nullable JsonNode cell) {
    JsonNode ordinals = P4kReducedCells.child(cell, "portOrdinals");
    return P4kReducedCells.isNoObject(cell)
        || P4kReducedCells.isNoList(ordinals)
        || P4kReducedCells.isUnusable(
            P4kReducedCells.child(cell, "loadoutRecordIndex"), P4kReducedCells::whole)
        || P4kReducedCells.list(ordinals).stream()
            .anyMatch(ordinal -> P4kReducedCells.integer(ordinal) == null);
  }
}
