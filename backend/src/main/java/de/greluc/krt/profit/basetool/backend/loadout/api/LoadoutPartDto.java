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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A part of a loadout as a member reads it.
 *
 * @param itemId the catalogue item
 * @param name its name
 * @param nameDe its German name, or {@code null}
 * @param type its type in the game files, or {@code null}
 * @param subType its subtype in the game files, or {@code null}
 * @param size its size in the game files, or {@code null}
 */
public record LoadoutPartDto(
    @NotNull UUID itemId,
    @NotNull String name,
    @Nullable String nameDe,
    @Nullable String type,
    @Nullable String subType,
    @Nullable Integer size) {

  /**
   * Maps an item.
   *
   * @param item the item's facts
   * @return the part
   */
  public static @NotNull LoadoutPartDto of(@NotNull LoadoutItem item) {
    return new LoadoutPartDto(
        item.id(), item.name(), item.nameDe(), item.type(), item.subType(), item.size());
  }

  /**
   * Maps the item of a slot that can be empty.
   *
   * @param item the item's facts, or {@code null}
   * @return the part, or {@code null} without an item
   */
  public static @Nullable LoadoutPartDto ofNullable(@Nullable LoadoutItem item) {
    return item == null ? null : of(item);
  }
}
