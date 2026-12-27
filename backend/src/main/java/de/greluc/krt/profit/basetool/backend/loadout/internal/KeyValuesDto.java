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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The values a line about a loadout names (REQ-LOADOUT-035, REQ-MISSION-039).
 *
 * @param nominalDps the damage per second of the weapons that fire projectiles, or {@code null}
 *     without one
 * @param beamDps the damage per second of the beam weapons, or {@code null} without one
 * @param shieldCapacity the installed shield capacity, or {@code null} without a shield
 * @param missiles the damage of every mounted missile, or {@code null} without one
 * @param quantumSpeed the speed of the quantum drive in metres per second, or {@code null} without
 *     a drive or when it is unknown
 * @param cargo the normal cargo hold in SCU, or {@code null} without a grid
 */
public record KeyValuesDto(
    @Nullable LoadoutSumDto<NominalProjectile.Channels> nominalDps,
    @Nullable LoadoutSumDto<Double> beamDps,
    @Nullable LoadoutSumDto<Double> shieldCapacity,
    @Nullable LoadoutSumDto<NominalProjectile.Channels> missiles,
    @Nullable Double quantumSpeed,
    @Nullable LoadoutSumDto<Double> cargo) {

  /**
   * Computes the values.
   *
   * @param resolved the resolved loadout
   * @param parts its mounted parts
   * @return the values
   */
  static @NotNull KeyValuesDto of(
      @NotNull ResolvedLoadout resolved, @NotNull List<CountedPart> parts) {
    LoadoutValuesDto values = LoadoutValuesDto.of(parts, List.of(), null, null);
    return new KeyValuesDto(
        values.damage().nominalDps(),
        values.damage().beamDps(),
        values.defence().shieldCapacity(),
        values.damage().missiles(),
        quantumSpeed(DriveSlot.of(resolved), parts),
        values.resources().cargo());
  }

  private static @Nullable Double quantumSpeed(
      @Nullable ResolvedSlot drive, @NotNull List<CountedPart> parts) {
    return drive == null
        ? null
        : parts.stream()
            .filter(part -> part.slot().path().equals(drive.path()))
            .findFirst()
            .map(part -> part.stat(BlueprintStatProperty.QUANTUM_SPEED).value())
            .orElse(null);
  }
}
