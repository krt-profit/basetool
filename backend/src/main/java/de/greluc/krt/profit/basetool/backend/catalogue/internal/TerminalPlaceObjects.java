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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Finds the starmap object of each UEX terminal's place (REQ-P4K-043): the terminal's own link,
 * else that of its nearest linked UEX parent.
 */
@Component
@RequiredArgsConstructor
class TerminalPlaceObjects {

  private final StarmapPlaceRows placeRows;

  /**
   * Reads the links as stored and finds the object of every terminal's place.
   *
   * @return the starmap object's id by terminal; a terminal without a linked place is left out
   */
  @NotNull
  Map<StarmapPlaceRow, UUID> byTerminal() {
    StarmapParentLinks<UUID> links = new StarmapParentLinks<>();
    for (StarmapPlaceKind kind : StarmapPlaceKind.values()) {
      if (kind == StarmapPlaceKind.TERMINAL) {
        continue;
      }
      for (StarmapPlaceRow row : placeRows.rows(kind)) {
        if (row.starmapObjectId() != null) {
          links.put(row, row.starmapObjectId());
        }
      }
    }
    Map<StarmapPlaceKind, Map<String, UUID>> linked = links.byKind();
    Map<StarmapPlaceRow, UUID> objects = new LinkedHashMap<>();
    for (StarmapPlaceRow terminal : placeRows.rows(StarmapPlaceKind.TERMINAL)) {
      UUID object = objectOf(terminal, linked);
      if (object != null) {
        objects.put(terminal, object);
      }
    }
    return objects;
  }

  @Nullable
  private static UUID objectOf(
      @NotNull StarmapPlaceRow terminal, @NotNull Map<StarmapPlaceKind, Map<String, UUID>> linked) {
    return terminal.starmapObjectId() != null
        ? terminal.starmapObjectId()
        : terminal.nearestLinkedParent(linked);
  }
}
