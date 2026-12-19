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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.HashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The base values of one fire mode and ammunition of a blueprint's crafted weapon, before
 * ingredient quality applies (REQ-P4K-030, ADR-0449): the {@code weapon_damage} modifier scales
 * {@code damagePerPellet} and {@code damagePerSecond}, the {@code weapon_firerate} modifier scales
 * {@code fireRate}. A tool beam's values do not change with quality.
 *
 * @param modeIndex the fire mode's slot in the weapon, counted from zero
 * @param modeKind the kind of the fire mode
 * @param ammunitionRole the role of the ammunition, or {@code null} when the catalogue names none
 * @param pellets the projectiles one discharge fires, or {@code null} when unstated
 * @param damagePerPellet the damage of one projectile, or {@code null} when unstated
 * @param fireRate the discharges per minute, or {@code null} when unstated
 * @param damagePerSecond the damage per second of a beam, or {@code null} when unstated
 * @param fullDamageRange the distance in metres up to which a beam deals its full damage, or {@code
 *     null} when unstated
 * @param zeroDamageRange the distance in metres from which a beam deals no damage, or {@code null}
 *     when unstated
 * @param healthRepairRate a salvage or repair beam's highest health repair rate, or {@code null}
 *     when unstated
 * @param damageMapRepairRate a salvage or repair beam's highest damage-map repair rate, or {@code
 *     null} when unstated
 * @param materialEfficiency a salvage or repair beam's material efficiency, or {@code null} when
 *     unstated
 * @param healingDoseRate a healing beam's dose rate in thousandths of an SCU per second, or {@code
 *     null} when unstated
 * @param collectionRate a gathering beam's collection rate, or {@code null} when unstated
 * @param flightDistance the metres a projectile flies before it expires, or {@code null} when
 *     unstated
 * @param alpha the damage of one discharge, {@code pellets × damagePerPellet}; {@code null} for a
 *     mode the p4kx weapon projection does not model or an unstated input
 * @param nominalDps the theoretical damage per second, {@code alpha × fireRate / 60}; {@code null}
 *     where {@code alpha} or the fire rate is
 */
public record BlueprintWeaponModeDto(
    int modeIndex,
    @NotNull WeaponFireModeKind modeKind,
    @Nullable WeaponAmmunitionRole ammunitionRole,
    @Nullable Integer pellets,
    @Nullable Double damagePerPellet,
    @Nullable Double fireRate,
    @Nullable Double damagePerSecond,
    @Nullable Double fullDamageRange,
    @Nullable Double zeroDamageRange,
    @Nullable Double healthRepairRate,
    @Nullable Double damageMapRepairRate,
    @Nullable Double materialEfficiency,
    @Nullable Double healingDoseRate,
    @Nullable Double collectionRate,
    @Nullable Double flightDistance,
    @Nullable Double alpha,
    @Nullable Double nominalDps) {

  /** The one damage channel of a stored entry, whose damage per projectile is a single total. */
  private static final String DAMAGE_CHANNEL = "total";

  /** The launcher multiplier of a stored entry, whose damage per projectile already carries it. */
  private static final double STORED_LAUNCHER_MULTIPLIER = 1.0d;

  /**
   * Maps a stored entry to its DTO, deriving the alpha and the theoretical damage per second.
   *
   * @param mode the stored entry
   * @return the DTO carrying the entry's mode, ammunition role and values, tool values included
   */
  @NotNull
  public static BlueprintWeaponModeDto of(@NotNull GameItemWeaponMode mode) {
    NominalProjectile.Values projection =
        projection(
            mode.getModeKind(), mode.getPellets(), mode.getDamagePerPellet(), mode.getFireRate());
    return new BlueprintWeaponModeDto(
        mode.getModeIndex(),
        mode.getModeKind(),
        mode.getAmmunitionRole(),
        mode.getPellets(),
        mode.getDamagePerPellet(),
        mode.getFireRate(),
        mode.getDamagePerSecond(),
        mode.getFullDamageRange(),
        mode.getZeroDamageRange(),
        mode.getHealthRepairRate(),
        mode.getDamageMapRepairRate(),
        mode.getMaterialEfficiency(),
        mode.getHealingDoseRate(),
        mode.getCollectionRate(),
        mode.getFlightDistance(),
        projection == null ? null : NominalProjectile.total(projection.alpha()),
        projection == null ? null : NominalProjectile.total(projection.nominalDps()));
  }

  /**
   * Derives a mode's alpha and theoretical damage per second as the p4kx weapon projection does
   * ({@code formulaVersion} 1), through {@link NominalProjectile}.
   *
   * @param kind the mode's kind
   * @param pellets the projectiles per discharge, or {@code null}
   * @param damagePerPellet the damage of one projectile, launcher multiplier applied, or {@code
   *     null}
   * @param fireRate the discharges per minute, or {@code null}
   * @return the values; {@code null} for a burst, charged, beam or tool mode, which the projection
   *     does not give as a nominal bullet
   */
  @Nullable
  public static NominalProjectile.Values projection(
      @NotNull WeaponFireModeKind kind,
      @Nullable Integer pellets,
      @Nullable Double damagePerPellet,
      @Nullable Double fireRate) {
    boolean modelled =
        switch (kind) {
          case SINGLE, RAPID, SEQUENCE, PARALLEL, CONDITIONAL, OTHER -> true;
          case BURST, CHARGED, BEAM, SALVAGE_REPAIR, HEALING, GATHERING, TRACTOR -> false;
        };
    if (!modelled) {
      return null;
    }
    Map<String, Double> damage = new HashMap<>();
    damage.put(DAMAGE_CHANNEL, damagePerPellet);
    return NominalProjectile.of(damage, pellets, STORED_LAUNCHER_MULTIPLIER, fireRate, null, null);
  }
}
