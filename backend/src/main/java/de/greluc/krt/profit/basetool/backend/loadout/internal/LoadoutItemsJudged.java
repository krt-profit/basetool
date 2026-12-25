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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The loadouts that hold items the catalogue started or stopped offering were announced, and the
 * change is about to commit.
 *
 * @param itemIds the items
 * @param loadoutIds the announced loadouts
 */
record LoadoutItemsJudged(
    @NotNull @Unmodifiable Set<UUID> itemIds, @NotNull @Unmodifiable Set<UUID> loadoutIds) {

  /**
   * Copies the ids.
   *
   * @param itemIds the items
   * @param loadoutIds the loadouts
   */
  LoadoutItemsJudged {
    itemIds = Set.copyOf(itemIds);
    loadoutIds = Set.copyOf(loadoutIds);
  }
}
