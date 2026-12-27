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
 * Reports a wrong value of an own loadout (REQ-LCALC-009).
 *
 * @param value the value
 * @param shown the number the game showed
 * @param text what is special about the setup, or {@code null}
 * @param entries the slots the member sets at present, unsaved ones included
 * @param assignments who fires the assigned top mounts
 */
@DtoMirror
public record LoadoutValueReportRequest(
    @NotNull LoadoutValueKind value,
    @NotNull Double shown,
    @Nullable String text,
    @NotNull @Unmodifiable List<SlotEntryRequest> entries,
    @NotNull @Unmodifiable List<SlotAssignmentDto> assignments) {

  /**
   * Copies the lists.
   *
   * @param value the value
   * @param shown the number the game showed
   * @param text what is special about the setup
   * @param entries the slots the member sets at present
   * @param assignments who fires the assigned top mounts
   */
  public LoadoutValueReportRequest {
    entries = List.copyOf(entries);
    assignments = List.copyOf(assignments);
  }

  /**
   * Leaves the text and the parts out.
   *
   * @return the masked text
   */
  @Override
  public @NotNull String toString() {
    return "LoadoutValueReportRequest[value=" + value + "]";
  }
}
