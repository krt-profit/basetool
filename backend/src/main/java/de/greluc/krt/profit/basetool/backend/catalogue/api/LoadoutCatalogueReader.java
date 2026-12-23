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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Reads the port trees and item facts of loadouts in bulk (REQ-P4K-103). */
public interface LoadoutCatalogueReader {

  /**
   * Reads the trees of some ship types and items, and the facts of these items and of every item
   * the trees hold, with a number of queries that does not depend on how many there are.
   *
   * @param shipTypeIds the ship types
   * @param itemIds the items a loadout names
   * @return the snapshot
   */
  @NotNull
  LoadoutCatalogue read(@NotNull Collection<UUID> shipTypeIds, @NotNull Collection<UUID> itemIds);
}
