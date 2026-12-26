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
 * What protects a ship (REQ-LCALC-003).
 *
 * @param shieldCapacity the installed shield capacity, backup shields included, or {@code null}
 *     without a shield generator
 * @param shields the shield generators in game order of their slots
 * @param armour the mounted armour
 * @param hullHealth the health of the ship's hull, or {@code null} when unknown
 */
@DtoMirror
public record LoadoutDefenceDto(
    @Nullable LoadoutSumDto<Double> shieldCapacity,
    @NotNull @Unmodifiable List<LoadoutShieldDto> shields,
    @NotNull @Unmodifiable List<LoadoutArmourDto> armour,
    @Nullable Double hullHealth) {

  /**
   * Copies the lists.
   *
   * @param shieldCapacity the installed shield capacity
   * @param shields the shield generators in game order of their slots
   * @param armour the mounted armour
   * @param hullHealth the health of the ship's hull
   */
  public LoadoutDefenceDto {
    shields = List.copyOf(shields);
    armour = List.copyOf(armour);
  }
}
