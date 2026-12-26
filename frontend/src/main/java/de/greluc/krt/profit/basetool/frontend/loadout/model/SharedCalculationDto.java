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
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The values of a shared loadout, computed as if no part had a crafting quality (REQ-LOADOUT-038).
 *
 * @param buildVersion the version of the Build they are read from, or {@code null} before the first
 *     import
 * @param formulaVersion the version of p4kx's formula contract they are computed by
 * @param disputed the values three members reported off for this ship type (REQ-LCALC-011)
 * @param values the values
 * @param standard the values of the default loadout with the same weapon assignment
 */
@DtoMirror
public record SharedCalculationDto(
    @Nullable String buildVersion,
    int formulaVersion,
    @NotNull @Unmodifiable Set<LoadoutValueKind> disputed,
    @NotNull LoadoutValuesDto values,
    @NotNull LoadoutValuesDto standard) {

  /**
   * Copies the disputed values.
   *
   * @param buildVersion the version of the Build
   * @param formulaVersion the version of the formula contract
   * @param disputed the disputed values
   * @param values the values
   * @param standard the values of the default loadout
   */
  public SharedCalculationDto {
    disputed = Set.copyOf(disputed);
  }
}
