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
 * The tab „Paare" of the page „Loaner-Matrix": every granting type with its pairs (REQ-HANGAR-040).
 *
 * @param revisionCount how many revisions are kept, for the tab „Revisionen"
 * @param textCount how many distinct texts the kept revisions hold, for the tab „Texte"
 * @param grantingTypes the concept ships and every type an override names as granting, by name
 */
public record LoanerPairsDto(
    long revisionCount,
    long textCount,
    @NotNull @Unmodifiable List<LoanerGrantingTypeDto> grantingTypes) {

  /**
   * Copies the types so the tab stays immutable.
   *
   * @param revisionCount how many revisions are kept
   * @param textCount how many distinct texts the kept revisions hold
   * @param grantingTypes the granting types
   */
  public LoanerPairsDto {
    grantingTypes = List.copyOf(grantingTypes);
  }
}
