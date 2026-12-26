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
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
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
   * Finds the object of every terminal's place.
   *
   * @return the starmap object's id by terminal; a terminal without a linked place is left out
   */
  @NotNull
  Map<UUID, UUID> byTerminal() {
    return byId(byRow());
  }

  /**
   * Finds the object of every terminal's place, as {@link #byTerminal()} does.
   *
   * @return the starmap object's id by the terminal's row
   */
  @NotNull
  Map<StarmapPlaceRow, UUID> byRow() {
    return objectsOf(placeRows.rows(StarmapPlaceKind.TERMINAL));
  }

  /**
   * Finds the objects of some terminals' places.
   *
   * @param terminalIds the terminals
   * @return the starmap object's id by terminal; a terminal without a linked place is left out
   */
  @NotNull
  Map<UUID, UUID> of(@NotNull Collection<UUID> terminalIds) {
    return terminalIds.isEmpty()
        ? Map.of()
        : byId(objectsOf(placeRows.rows(StarmapPlaceKind.TERMINAL, terminalIds)));
  }

  /**
   * Finds the terminals whose place is an object, as {@link #byTerminal()} does.
   *
   * @param objectId the starmap object
   * @return the object's id by terminal
   */
  @NotNull
  Map<UUID, UUID> at(@NotNull UUID objectId) {
    List<StarmapPlaceRow> candidates =
        new ArrayList<>(placeRows.rowsAt(StarmapPlaceKind.TERMINAL, objectId));
    StarmapParentLinks<UUID> here = new StarmapParentLinks<>();
    for (StarmapPlaceKind kind : StarmapPlaceKind.values()) {
      if (kind != StarmapPlaceKind.TERMINAL) {
        placeRows.rowsAt(kind, objectId).forEach(row -> here.put(row, objectId));
      }
    }
    if (!here.byKind().isEmpty()) {
      placeRows.unlinkedRows(StarmapPlaceKind.TERMINAL).stream()
          .filter(terminal -> !terminal.linkedParents(here.byKind()).isEmpty())
          .forEach(candidates::add);
    }
    Map<UUID, UUID> placed = byId(objectsOf(candidates));
    placed.values().removeIf(place -> !place.equals(objectId));
    return placed;
  }

  /**
   * Finds the objects of terminals, reading only the links of the parents they name.
   *
   * @param terminals the terminals
   * @return the starmap object's id by the terminal's row
   */
  @NotNull
  private Map<StarmapPlaceRow, UUID> objectsOf(@NotNull List<StarmapPlaceRow> terminals) {
    StarmapParentLinks<UUID> links = new StarmapParentLinks<>();
    for (StarmapPlaceKind kind : kindsNamedBy(terminals)) {
      placeRows
          .linkedRows(kind)
          .forEach(row -> links.put(row, Objects.requireNonNull(row.starmapObjectId())));
    }
    Map<StarmapPlaceRow, UUID> objects = new LinkedHashMap<>();
    for (StarmapPlaceRow terminal : terminals) {
      UUID object =
          terminal.starmapObjectId() != null
              ? terminal.starmapObjectId()
              : terminal.nearestLinkedParent(links.byKind());
      if (object != null) {
        objects.put(terminal, object);
      }
    }
    return objects;
  }

  @NotNull
  private static Map<UUID, UUID> byId(@NotNull Map<StarmapPlaceRow, UUID> objects) {
    Map<UUID, UUID> byId = new LinkedHashMap<>();
    objects.forEach((terminal, object) -> byId.put(terminal.id(), object));
    return byId;
  }

  @NotNull
  private static Set<StarmapPlaceKind> kindsNamedBy(@NotNull List<StarmapPlaceRow> terminals) {
    Set<StarmapPlaceKind> kinds = EnumSet.noneOf(StarmapPlaceKind.class);
    for (StarmapPlaceRow terminal : terminals) {
      if (terminal.starmapObjectId() == null) {
        kinds.add(StarmapPlaceKind.STAR_SYSTEM);
        for (StarmapPlaceKind.Parent parent : StarmapPlaceKind.TERMINAL.getParents()) {
          if (terminal.parentName(parent) != null) {
            kinds.add(parent.kind());
          }
        }
      }
    }
    return kinds;
  }
}
