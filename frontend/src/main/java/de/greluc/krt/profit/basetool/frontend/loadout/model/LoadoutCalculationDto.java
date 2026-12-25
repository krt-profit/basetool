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
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the slots of a ship add up to (REQ-LCALC-003, REQ-LCALC-005).
 *
 * @param shipId the ship
 * @param shipTypeId its type
 * @param buildVersion the version of the Build the values are read from, or {@code null} before the
 *     first import
 * @param formulaVersion the version of p4kx's formula contract they are computed by (REQ-LCALC-002)
 * @param dormant whether the ship type carries no loadouts at present, so nothing is computed
 * @param standIns the slots whose entry does not hold, with the factory part that counts in its
 *     place, then the entries whose slot is gone, without a part
 * @param withoutBlueprint the crafted parts that count at their factory values, since it is not
 *     known which blueprint made them
 * @param disputed the values three members reported off for this ship type (REQ-LCALC-011)
 * @param values the values, or {@code null} for a dormant loadout
 */
@DtoMirror
public record LoadoutCalculationDto(
    @NotNull UUID shipId,
    @NotNull UUID shipTypeId,
    @Nullable String buildVersion,
    int formulaVersion,
    boolean dormant,
    @NotNull @Unmodifiable List<SlotPartDto> standIns,
    @NotNull @Unmodifiable List<SlotPartDto> withoutBlueprint,
    @NotNull @Unmodifiable Set<LoadoutValueKind> disputed,
    @Nullable LoadoutValuesDto values) {

  /**
   * Copies the lists.
   *
   * @param shipId the ship
   * @param shipTypeId its type
   * @param buildVersion the version of the Build the values are read from
   * @param formulaVersion the version of p4kx's formula contract they are computed by
   * @param dormant whether the ship type carries no loadouts at present
   * @param standIns the slots whose entry does not hold
   * @param withoutBlueprint the crafted parts that count at their factory values
   * @param disputed the disputed values
   * @param values the values
   */
  public LoadoutCalculationDto {
    standIns = List.copyOf(standIns);
    withoutBlueprint = List.copyOf(withoutBlueprint);
    disputed = Set.copyOf(disputed);
  }
}
