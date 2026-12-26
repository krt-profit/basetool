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

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The player storage the game registers for a starmap object (REQ-P4K-083), as the admin starmap
 * page shows it.
 *
 * @param slots how many storage slots register the object, at least one
 * @param visibleToPlayer whether the game lists the storage to the player, or {@code null}
 * @param lawful whether the storage is a lawful one, or {@code null}
 * @param impoundLocation whether the storage holds impounded goods, or {@code null}
 */
public record StarmapStorageDto(
    int slots,
    @Nullable Boolean visibleToPlayer,
    @Nullable Boolean lawful,
    @Nullable Boolean impoundLocation) {

  /**
   * Reads an object's own registration.
   *
   * @param object the object
   * @return its registration, or {@code null} when the game registers none
   */
  @Nullable
  static StarmapStorageDto of(@NotNull StarmapObject object) {
    Integer slots = object.getStorageSlots();
    return slots == null
        ? null
        : new StarmapStorageDto(
            slots,
            object.getStorageVisibleToPlayer(),
            object.getStorageLawful(),
            object.getStorageImpoundLocation());
  }
}
