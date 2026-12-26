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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipPowerPools;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The values of a loadout (REQ-LCALC-003). A value no rule is evidenced for has no field.
 *
 * @param damage the weapons and missiles
 * @param defence the shields, the armour and the hull
 * @param resources the power, cooling and cargo
 * @param travel the flight, quantum and signature values
 */
public record LoadoutValuesDto(
    @NotNull LoadoutDamageDto damage,
    @NotNull LoadoutDefenceDto defence,
    @NotNull LoadoutResourcesDto resources,
    @NotNull LoadoutTravelDto travel) {

  /**
   * Computes the values of some mounted parts.
   *
   * @param parts the parts in game order of their slots
   * @param mounts who fires each top mount; a weapon below none of them counts as the pilot's
   * @param hullHealth the health of the ship type, or {@code null}
   * @param powerPools the power pools of the ship type, or {@code null}
   * @return the values
   */
  static @NotNull LoadoutValuesDto of(
      @NotNull List<CountedPart> parts,
      @NotNull List<WeaponGroups.FiredMount> mounts,
      @Nullable Double hullHealth,
      @Nullable ShipPowerPools powerPools) {
    return new LoadoutValuesDto(
        DamageValues.of(parts, mounts),
        DefenceValues.of(parts, hullHealth),
        ResourceValues.of(parts, powerPools),
        TravelValues.of(parts));
  }
}
