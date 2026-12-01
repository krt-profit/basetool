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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One row of the waiting revision's diff box „Neu" / „Entfällt" (REQ-HANGAR-033): the row as the
 * article writes it and the pair overrides it affects.
 *
 * @param text the row as the article writes it
 * @param overrides the pair overrides the row affects, by granting type and then loaner type name
 */
public record LoanerDiffRowDto(
    @NotNull LoanerMatrixRowText text,
    @NotNull @Unmodifiable List<LoanerAffectedOverrideDto> overrides) {

  /**
   * Copies the overrides so the row stays immutable.
   *
   * @param text the row as the article writes it
   * @param overrides the pair overrides the row affects
   */
  public LoanerDiffRowDto {
    overrides = List.copyOf(overrides);
  }
}
