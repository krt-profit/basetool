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

import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the weapons of a loadout deal (REQ-LCALC-003); a sum is {@code null} when nothing mounted
 * contributes to it.
 *
 * @param alpha the damage of one discharge of every weapon that fires projectiles
 * @param nominalDps the damage per second of these weapons in continuous fire
 * @param beamDps the damage per second of the beam weapons, part of no other sum
 * @param missiles the damage of every mounted missile, torpedo and bomb
 * @param weapons the weapons in game order of their slots
 * @param groups the same weapons by who fires them: the pilot's first, then each group of its own
 *     in game order; a group without a weapon is left out
 */
public record LoadoutDamageDto(
    @Nullable LoadoutSumDto<NominalProjectile.Channels> alpha,
    @Nullable LoadoutSumDto<NominalProjectile.Channels> nominalDps,
    @Nullable LoadoutSumDto<Double> beamDps,
    @Nullable LoadoutSumDto<NominalProjectile.Channels> missiles,
    @NotNull @Unmodifiable List<LoadoutWeaponDto> weapons,
    @NotNull @Unmodifiable List<LoadoutWeaponGroupDto> groups) {

  /**
   * Copies the lists.
   *
   * @param alpha the damage of one discharge
   * @param nominalDps the damage per second
   * @param beamDps the damage per second of the beams
   * @param missiles the missile damage
   * @param weapons the weapons
   * @param groups the weapon groups
   */
  public LoadoutDamageDto {
    weapons = List.copyOf(weapons);
    groups = List.copyOf(groups);
  }
}
