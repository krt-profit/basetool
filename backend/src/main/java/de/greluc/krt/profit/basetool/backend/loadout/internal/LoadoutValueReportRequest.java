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

import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Write DTO that reports a wrong value of an own loadout (REQ-LCALC-009). It carries the slots as
 * the editor holds them and never the calculator's value, which the backend computes itself.
 *
 * @param value the value
 * @param shown the number the game showed
 * @param text what is special about the setup, at most 500 characters, or {@code null}
 * @param entries the slots the member sets at present, unsaved ones included
 * @param assignments who fires the assigned top mounts
 */
public record LoadoutValueReportRequest(
    @NotNull LoadoutValueKind value,
    @NotNull @DecimalMin("0") @DecimalMax("1000000000000") Double shown,
    @Nullable String text,
    @NotNull @Size(max = LoadoutLimits.MAX_ENTRIES) List<@NotNull @Valid SlotEntryRequest> entries,
    @NotNull @Size(max = LoadoutLimits.MAX_ENTRIES)
        List<@NotNull @Valid SlotAssignmentDto> assignments) {

  /** Strips and composes the text; a blank one counts as none. */
  public LoadoutValueReportRequest {
    text = StringNormalization.blankToNull(StringNormalization.stripAndCompose(text));
  }

  /**
   * Leaves the text and the parts out.
   *
   * @return the masked text
   */
  @Override
  public String toString() {
    return "LoadoutValueReportRequest[value=" + value + "]";
  }
}
