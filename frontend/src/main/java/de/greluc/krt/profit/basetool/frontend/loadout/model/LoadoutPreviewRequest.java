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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Asks how some slots of a ship read, saved or not (REQ-LOADOUT-027, REQ-LOADOUT-028).
 *
 * @param entries the slots the member sets, each at most once; every other slot follows the default
 *     loadout
 * @param paintItemId the paint, or {@code null} for the factory paint
 * @param assignments who fires the assigned top mounts
 */
@DtoMirror
public record LoadoutPreviewRequest(
    @NotNull @Unmodifiable List<SlotEntryRequest> entries,
    @Nullable UUID paintItemId,
    @NotNull @Unmodifiable List<SlotAssignmentDto> assignments) {

  /**
   * Copies the lists.
   *
   * @param entries the slots the member sets
   * @param paintItemId the paint
   * @param assignments who fires the assigned top mounts
   */
  public LoadoutPreviewRequest {
    entries = List.copyOf(entries);
    assignments = List.copyOf(assignments);
  }
}
