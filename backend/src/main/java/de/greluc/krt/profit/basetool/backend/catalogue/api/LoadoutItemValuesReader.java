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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Reads the values of a loadout's parts in bulk (REQ-LCALC-003). */
public interface LoadoutItemValuesReader {

  /**
   * Reads the values of some items with a number of queries that does not depend on how many there
   * are.
   *
   * @param itemIds the items
   * @return the values by item, one entry per item asked for
   */
  @NotNull
  @Unmodifiable
  Map<UUID, LoadoutItemValues> read(@NotNull Collection<UUID> itemIds);

  /**
   * Reads the values of some factory parts that are no catalogue items (REQ-P4K-123), with one
   * query.
   *
   * @param itemGuids the parts' GUIDs in the game files
   * @return the values by GUID, without an entry for a part that is not stored
   */
  @NotNull
  @Unmodifiable
  Map<UUID, LoadoutItemValues> readFactoryParts(@NotNull Collection<UUID> itemGuids);
}
