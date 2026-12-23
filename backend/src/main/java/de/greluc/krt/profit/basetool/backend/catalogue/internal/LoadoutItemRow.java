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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemTags;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A catalogue item with its stored tags as {@link LoadoutItemRepository} reads it.
 *
 * @param id the catalogue item
 * @param name the item's name
 * @param nameDe the item's German name, or {@code null}
 * @param type the item's type in the game files, or {@code null}
 * @param subType the item's subtype in the game files, or {@code null}
 * @param size the item's size in the game files, or {@code null}
 * @param selectable whether a new reference may take it
 * @param tags the tags it carries, or {@code null} without a stored tag row
 * @param requiredTags the tags it requires, or {@code null} without a stored tag row
 */
public record LoadoutItemRow(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String nameDe,
    @Nullable String type,
    @Nullable String subType,
    @Nullable Integer size,
    boolean selectable,
    @Nullable List<String> tags,
    @Nullable List<String> requiredTags) {

  /**
   * Returns the facts other modules and the fit rule read.
   *
   * @return the item, without tags when no tag row is stored
   */
  @NotNull
  LoadoutItem item() {
    return new LoadoutItem(
        id,
        name,
        nameDe,
        type,
        subType,
        size,
        selectable,
        tags == null || requiredTags == null ? null : new LoadoutItemTags(tags, requiredTags));
  }
}
