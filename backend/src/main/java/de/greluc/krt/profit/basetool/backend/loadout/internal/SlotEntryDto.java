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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One slot a member set in a loadout.
 *
 * @param slot the slot's path, the port names from the ship down joined with {@code /}
 * @param itemId the part, or {@code null} for a slot left explicitly empty
 */
public record SlotEntryDto(@NotNull String slot, @Nullable UUID itemId) {

  /**
   * Maps an entry.
   *
   * @param entry the entry
   * @return the DTO
   */
  static @NotNull SlotEntryDto of(@NotNull SlotEntry entry) {
    return new SlotEntryDto(entry.slot(), entry.itemId());
  }
}
