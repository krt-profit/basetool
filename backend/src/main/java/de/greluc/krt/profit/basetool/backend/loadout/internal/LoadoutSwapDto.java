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

import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the slots hold after a swap that is not saved yet (REQ-LOADOUT-006).
 *
 * @param entries every slot the member sets after the swap, by path
 * @param dropped the parts below the slot that the new part has no fitting port for, in game order
 */
public record LoadoutSwapDto(
    @NotNull @Unmodifiable List<SlotEntryDto> entries,
    @NotNull @Unmodifiable List<SlotPartDto> dropped) {

  /**
   * Copies the lists.
   *
   * @param entries every slot the member sets after the swap
   * @param dropped the parts that are not taken over
   */
  public LoadoutSwapDto {
    entries = List.copyOf(entries);
    dropped = List.copyOf(dropped);
  }
}
