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
 * The building blocks of a slot's name, which the page words (REQ-LOADOUT-030). No two slots with
 * the same parent have equal ones.
 *
 * @param kind the equipment the slot takes
 * @param positions the position words in its port name, each once, in the order they stand there
 * @param number its number, from 1 in game order, among the slots with the same parent, kind and
 *     positions, or {@code null} for the only one
 */
@DtoMirror
public record SlotName(
    @NotNull LoadoutSlotKind kind,
    @NotNull @Unmodifiable List<SlotPosition> positions,
    @Nullable Integer number) {

  /**
   * Copies the positions.
   *
   * @param kind the equipment the slot takes
   * @param positions the position words
   * @param number its number
   */
  public SlotName {
    positions = List.copyOf(positions);
  }
}
