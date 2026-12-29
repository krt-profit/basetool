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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the ports of a default loadout that a member's loadout offers as slots (REQ-LOADOUT-004,
 * REQ-LOADOUT-029): equipment ports that are shown together with every port above them and share
 * their path with no other.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class OfferedSlots {

  /** The item types of the factory parts by item id. */
  private final Map<UUID, String> factoryPartTypes;

  private final Map<String, LoadoutSlotKind> kinds = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

  /**
   * Finds the slots of one tree.
   *
   * @param ports the tree's top-level ports
   * @param factoryPartTypes the item types of the factory parts by item id, which decide for the
   *     ports that state no type
   * @return the kind of each offered slot by its path, looked up ignoring case
   */
  @NotNull
  static Map<String, LoadoutSlotKind> of(
      @NotNull List<LoadoutPort> ports, @NotNull Map<UUID, String> factoryPartTypes) {
    OfferedSlots slots = new OfferedSlots(factoryPartTypes);
    slots.collect(ports, null);
    return slots.kinds;
  }

  /**
   * Collects the slots among siblings and below them; a hidden port hides every port below it.
   *
   * @param siblings the siblings
   * @param parentPath the path of the port above them, or {@code null} for the top level
   */
  private void collect(@NotNull List<LoadoutPort> siblings, @Nullable String parentPath) {
    for (LoadoutPort port : siblings) {
      if (port.shown()) {
        String path = port.path(parentPath);
        LoadoutSlotKind kind = LoadoutSlotKind.ofPort(port.types(), factoryPartType(port));
        if (kind != null && !port.pathShared()) {
          kinds.put(path, kind);
        }
        collect(port.ports(), path);
      }
    }
  }

  /**
   * Returns the type of a port's factory part.
   *
   * @param port the port
   * @return the type, or {@code null} when the port holds none the catalogue knows
   */
  private @Nullable String factoryPartType(@NotNull LoadoutPort port) {
    return port.itemId() == null ? null : factoryPartTypes.get(port.itemId());
  }
}
