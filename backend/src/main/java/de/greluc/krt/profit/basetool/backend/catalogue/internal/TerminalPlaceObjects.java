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

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Finds the starmap object each UEX terminal belongs to: its own link, else that of its nearest
 * linked UEX parent.
 */
@Component
@RequiredArgsConstructor
class TerminalPlaceObjects {

  private final StarmapPlaceRows placeRows;

  /**
   * Reads the links as stored and finds the nearest object of every terminal, down to the star
   * system it lies in (REQ-P4K-043).
   *
   * @return the starmap object's id by terminal; a terminal without a linked parent is left out
   */
  @NotNull
  Map<StarmapPlaceRow, UUID> byTerminal() {
    Map<StarmapPlaceKind, Map<String, UUID>> linked =
        linksOf(kind -> kind != StarmapPlaceKind.TERMINAL);
    Map<StarmapPlaceRow, UUID> objects = new LinkedHashMap<>();
    for (StarmapPlaceRow terminal : placeRows.rows(StarmapPlaceKind.TERMINAL)) {
      UUID object = objectOf(terminal, linked);
      if (object != null) {
        objects.put(terminal, object);
      }
    }
    return objects;
  }

  /**
   * Finds the starmap object that is each terminal's place (REQ-TRADE-116): a star, planet, moon or
   * orbit is none.
   *
   * @return the object's id by terminal id; a terminal without a place is left out
   */
  @NotNull
  Map<UUID, UUID> placeByTerminal() {
    Set<UUID> bodies = new HashSet<>();
    forEachLink(kind -> !kind.isPlace(), (_, object) -> bodies.add(object));
    Map<StarmapPlaceKind, Map<String, UUID>> linked =
        linksOf(kind -> kind.isPlace() && kind != StarmapPlaceKind.TERMINAL);
    Map<UUID, UUID> places = new HashMap<>();
    for (StarmapPlaceRow terminal : placeRows.rows(StarmapPlaceKind.TERMINAL)) {
      UUID object = objectOf(terminal, linked);
      if (object != null && !bodies.contains(object)) {
        places.put(terminal.id(), object);
      }
    }
    return places;
  }

  @NotNull
  private Map<StarmapPlaceKind, Map<String, UUID>> linksOf(
      @NotNull Predicate<StarmapPlaceKind> kinds) {
    StarmapParentLinks<UUID> links = new StarmapParentLinks<>();
    forEachLink(kinds, links::put);
    return links.byKind();
  }

  private void forEachLink(
      @NotNull Predicate<StarmapPlaceKind> kinds,
      @NotNull BiConsumer<StarmapPlaceRow, UUID> action) {
    for (StarmapPlaceKind kind : StarmapPlaceKind.values()) {
      if (!kinds.test(kind)) {
        continue;
      }
      for (StarmapPlaceRow row : placeRows.rows(kind)) {
        if (row.starmapObjectId() != null) {
          action.accept(row, row.starmapObjectId());
        }
      }
    }
  }

  @Nullable
  private static UUID objectOf(
      @NotNull StarmapPlaceRow terminal, @NotNull Map<StarmapPlaceKind, Map<String, UUID>> linked) {
    return terminal.starmapObjectId() != null
        ? terminal.starmapObjectId()
        : terminal.nearestLinkedParent(linked);
  }
}
