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
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the weapons one person fires deal (REQ-LCALC-006); a sum is {@code null} when no weapon of
 * the group contributes to it.
 *
 * @param mount the turret or mount that is a group of its own, or {@code null} for the pilot
 * @param pointDefence whether it is point defence, which fires alone
 * @param alpha the damage of one discharge of every weapon that fires projectiles
 * @param nominalDps the damage per second of these weapons in continuous fire
 * @param beamDps the damage per second of the beam weapons
 * @param weapons the slots of the weapons in game order
 */
public record LoadoutWeaponGroupDto(
    @Nullable SlotPartDto mount,
    boolean pointDefence,
    @Nullable LoadoutSumDto<NominalProjectile.Channels> alpha,
    @Nullable LoadoutSumDto<NominalProjectile.Channels> nominalDps,
    @Nullable LoadoutSumDto<Double> beamDps,
    @NotNull @Unmodifiable List<String> weapons) {

  /**
   * Copies the slots.
   *
   * @param mount the turret or mount
   * @param pointDefence whether it is point defence
   * @param alpha the damage of one discharge
   * @param nominalDps the damage per second
   * @param beamDps the damage per second of the beams
   * @param weapons the slots of the weapons
   */
  public LoadoutWeaponGroupDto {
    weapons = List.copyOf(weapons);
  }
}
