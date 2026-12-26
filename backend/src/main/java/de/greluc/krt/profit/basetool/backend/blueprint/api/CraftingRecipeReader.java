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

package de.greluc.krt.profit.basetool.backend.blueprint.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** The recipes that craft catalogue items, for other modules (REQ-LOADOUT-007, REQ-LOADOUT-008). */
public interface CraftingRecipeReader {

  /**
   * Reads the listed recipes with a P4K GUID that craft some items.
   *
   * @param itemIds the items
   * @return the recipes by item, by GUID; an item without one is absent
   */
  @NotNull
  @Unmodifiable
  Map<UUID, List<CraftingRecipe>> recipesOf(@NotNull Collection<UUID> itemIds);

  /**
   * Tells for each item that a listed recipe crafts whether a member owns its blueprint.
   *
   * @param userId the member's {@code app_user.id}
   * @param itemIds the items
   * @return whether the member owns it, by item; an item without a blueprint is absent
   */
  @NotNull
  @Unmodifiable
  Map<UUID, Boolean> ownedBlueprints(@NotNull UUID userId, @NotNull Collection<UUID> itemIds);
}
