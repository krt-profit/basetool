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
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponBurst;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponCharge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFalloff;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponHeat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponPenetration;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.List;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The values of one mounted ship weapon at its first fire mode (REQ-LCALC-003, REQ-LCALC-004);
 * {@code null} for a value that is unknown or does not apply.
 *
 * @param part the weapon with its slot
 * @param fireMode the kind of the fire mode that counts
 * @param fireModes how many fire modes the weapon has, zero when the catalogue states none
 * @param alpha the damage of one discharge per damage type
 * @param nominalDps the damage per second of continuous fire per damage type
 * @param nominalDpsAssumptions the assumptions the damage per second rests on, empty when it is
 *     evidenced
 * @param damagePerBurst the damage of one burst per damage type
 * @param fireRate the discharges per minute
 * @param fireRateAssumptions the assumptions the fire rate rests on, empty when it is evidenced
 * @param flightDistance the metres a projectile flies
 * @param beam the values of a beam weapon
 * @param burst the timing of a burst
 * @param charge the timing and effect of a charge
 * @param heat the heat and spin-up
 * @param penetration the penetration of a projectile
 * @param falloff the damage falloff of a projectile
 */
public record LoadoutWeaponDto(
    @NotNull SlotPartDto part,
    @Nullable WeaponFireModeKind fireMode,
    int fireModes,
    @Nullable NominalProjectile.Channels alpha,
    @With @Nullable NominalProjectile.Channels nominalDps,
    @With @NotNull @Unmodifiable List<ValueAssumption> nominalDpsAssumptions,
    @Nullable NominalProjectile.Channels damagePerBurst,
    @Nullable Double fireRate,
    @NotNull @Unmodifiable List<ValueAssumption> fireRateAssumptions,
    @Nullable Double flightDistance,
    @Nullable LoadoutBeamDto beam,
    @Nullable WeaponBurst burst,
    @Nullable WeaponCharge charge,
    @Nullable WeaponHeat heat,
    @Nullable WeaponPenetration penetration,
    @Nullable WeaponFalloff falloff) {

  /**
   * Builds a weapon whose values are unknown.
   *
   * @param part the weapon with its slot
   * @param fireMode the kind of its first fire mode, or {@code null}
   * @param fireModes how many fire modes it has
   * @return the weapon without values
   */
  static @NotNull LoadoutWeaponDto unknown(
      @NotNull SlotPartDto part, @Nullable WeaponFireModeKind fireMode, int fireModes) {
    return new LoadoutWeaponDto(
        part, fireMode, fireModes, null, null, List.of(), null, null, List.of(), null, null, null,
        null, null, null, null);
  }
}
