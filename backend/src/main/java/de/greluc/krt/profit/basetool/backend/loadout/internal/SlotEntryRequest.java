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

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One slot a save sets (REQ-LOADOUT-003).
 *
 * @param slot the slot's path, the port names from the ship down joined with {@code /}, compared
 *     ignoring case
 * @param itemId the part, or {@code null} to leave the slot explicitly empty
 */
public record SlotEntryRequest(
    @NotBlank @Size(max = SlotEntry.MAX_PATH) String slot, @Nullable UUID itemId) {

  /**
   * Returns the entry asked for.
   *
   * @return the entry
   */
  @NotNull
  SlotEntry entry() {
    return new SlotEntry(slot, itemId);
  }
}
