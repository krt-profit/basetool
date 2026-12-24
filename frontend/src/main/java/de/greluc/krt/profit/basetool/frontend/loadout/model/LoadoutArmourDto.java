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
 * The mounted armour of a ship (REQ-LCALC-003).
 *
 * @param part the armour with its slot
 * @param health its health, or {@code null} when unknown
 * @param facts its signature and damage multipliers, penetration and deflection values, as far as
 *     they are stated
 */
@DtoMirror
public record LoadoutArmourDto(
    @NotNull SlotPartDto part,
    @Nullable Double health,
    @NotNull @Unmodifiable List<LoadoutFactDto> facts) {

  /**
   * Copies the lists.
   *
   * @param part the armour with its slot
   * @param health its health
   * @param facts its signature and damage multipliers
   */
  public LoadoutArmourDto {
    facts = List.copyOf(facts);
  }
}
