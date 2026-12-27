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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Asks for the part dialog of a slot.
 *
 * @param slot the slot's path
 * @param entries the slots the member sets at present, unsaved ones included
 * @param mounted the part the slot holds, or {@code null} for none
 */
public record LoadoutPartsQuery(
    @NotNull String slot,
    @NotNull @Unmodifiable List<SlotEntryRequest> entries,
    @Nullable UUID mounted) {

  /**
   * Copies the slots.
   *
   * @param slot the slot's path
   * @param entries the slots the member sets at present
   * @param mounted the part the slot holds
   */
  public LoadoutPartsQuery {
    entries = List.copyOf(entries);
  }
}
