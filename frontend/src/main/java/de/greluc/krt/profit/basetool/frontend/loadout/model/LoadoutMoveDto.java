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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A loadout after an entry moved (REQ-LOADOUT-018).
 *
 * @param equipment what the loadout sets now
 * @param stayed the entries below the moved one that did not fit at the target and stay
 * @param notes the private notes with their slots, or {@code null}
 */
@DtoMirror
public record LoadoutMoveDto(
    @NotNull LoadoutEquipmentDto equipment,
    @NotNull @Unmodifiable List<SlotPartDto> stayed,
    @Nullable LoadoutNotesDto notes) {

  /**
   * Copies the entries that stay.
   *
   * @param equipment what the loadout sets now
   * @param stayed the entries that stay
   * @param notes the private notes
   */
  public LoadoutMoveDto {
    stayed = List.copyOf(stayed);
  }
}
