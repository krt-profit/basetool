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
 * What the owner of a shared loadout set in a slot, without how they got it (REQ-LOADOUT-038).
 *
 * @param part the part, or {@code null} for a slot left explicitly empty
 * @param stale whether it no longer holds, so the factory part stands in
 * @param retired whether the part is retired
 * @param verdict whether the slot takes the part
 * @param reasons every reason that holds against it
 */
@DtoMirror
public record SharedEntryDto(
    @Nullable LoadoutPartDto part,
    boolean stale,
    boolean retired,
    @NotNull LoadoutFitVerdict verdict,
    @NotNull @Unmodifiable List<String> reasons) {

  /**
   * Copies the reasons.
   *
   * @param part the part
   * @param stale whether it no longer holds
   * @param retired whether the part is retired
   * @param verdict whether the slot takes the part
   * @param reasons every reason that holds against it
   */
  public SharedEntryDto {
    reasons = List.copyOf(reasons);
  }

  /**
   * Gives the entry the form the slot table reads, with nothing about how the part was obtained.
   *
   * @return the entry
   */
  @NotNull
  ResolvedEntryDto resolved() {
    return new ResolvedEntryDto(
        part, stale, retired, verdict, reasons, null, null, false, List.of(), null);
  }
}
