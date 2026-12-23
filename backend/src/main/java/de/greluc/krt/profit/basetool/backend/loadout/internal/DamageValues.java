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

import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MissileValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Adds up what the weapons of a loadout deal (REQ-LCALC-003, REQ-LCALC-004). */
final class DamageValues {

  private DamageValues() {}

  /**
   * Computes the damage of a loadout.
   *
   * @param parts the mounted parts
   * @return the sums and every weapon
   */
  static @NotNull LoadoutDamageDto of(@NotNull List<CountedPart> parts) {
    List<LoadoutWeaponDto> weapons =
        parts.stream()
            .filter(part -> part.kind() == LoadoutSlotKind.WEAPON_GUN)
            .map(WeaponValues::of)
            .toList();
    return new LoadoutDamageDto(
        alpha(weapons), nominalDps(weapons), beamDps(weapons), missiles(parts), weapons);
  }

  /**
   * Adds up the damage of one discharge.
   *
   * @param weapons the weapons, the beam weapons among them left out
   * @return the sum, or {@code null} without a weapon that fires projectiles
   */
  static @Nullable LoadoutSumDto<NominalProjectile.Channels> alpha(
      @NotNull List<LoadoutWeaponDto> weapons) {
    InstalledSum<NominalProjectile.Channels> sum =
        new InstalledSum<>(NominalProjectile.Channels::plus);
    weapons.stream()
        .filter(weapon -> weapon.beam() == null)
        .forEach(weapon -> sum.add(weapon.part(), weapon.alpha(), List.of()));
    return sum.total();
  }

  /**
   * Adds up the nominal damage per second.
   *
   * @param weapons the weapons, the beam weapons among them left out
   * @return the sum, or {@code null} without a weapon that fires projectiles
   */
  static @Nullable LoadoutSumDto<NominalProjectile.Channels> nominalDps(
      @NotNull List<LoadoutWeaponDto> weapons) {
    InstalledSum<NominalProjectile.Channels> sum =
        new InstalledSum<>(NominalProjectile.Channels::plus);
    weapons.stream()
        .filter(weapon -> weapon.beam() == null)
        .forEach(
            weapon -> sum.add(weapon.part(), weapon.nominalDps(), weapon.fireRateAssumptions()));
    return sum.total();
  }

  private static @Nullable LoadoutSumDto<Double> beamDps(@NotNull List<LoadoutWeaponDto> weapons) {
    InstalledSum<Double> sum = new InstalledSum<>(Double::sum);
    for (LoadoutWeaponDto weapon : weapons) {
      LoadoutBeamDto beam = weapon.beam();
      if (beam != null) {
        sum.add(weapon.part(), beam.damagePerSecond(), List.of());
      }
    }
    return sum.total();
  }

  /**
   * Adds up the damage of the mounted missiles, torpedoes and bombs, each once.
   *
   * @param parts the mounted parts
   * @return the sum, or {@code null} without one
   */
  static @Nullable LoadoutSumDto<NominalProjectile.Channels> missiles(
      @NotNull List<CountedPart> parts) {
    InstalledSum<NominalProjectile.Channels> sum =
        new InstalledSum<>(NominalProjectile.Channels::plus);
    for (CountedPart part : parts) {
      LoadoutSlotKind kind = part.kind();
      if (kind == LoadoutSlotKind.MISSILE || kind == LoadoutSlotKind.BOMB) {
        MissileValues missile = part.values().missile();
        Map<String, Double> damage = missile == null ? null : stated(missile.damage());
        sum.add(
            part.named(), damage == null ? null : NominalProjectile.Channels.of(damage), List.of());
      }
    }
    return sum.total();
  }

  /**
   * Lists the damage per type the catalogue states.
   *
   * @param damage the stored damage, or {@code null}
   * @return the damage by type, or {@code null} when no type is stated, which is not a zero
   */
  static @Nullable Map<String, Double> stated(@Nullable DamageByType damage) {
    Map<String, Double> channels = damage == null ? Map.of() : damage.channels();
    return channels.isEmpty() ? null : channels;
  }
}
