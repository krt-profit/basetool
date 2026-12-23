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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedValue;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponBurst;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponModeDetails;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Computes a mounted ship weapon at its first fire mode by p4kx's weapon projection
 * (REQ-LCALC-003).
 *
 * <p>A mode with several entries, such as one per ammunition, has no value of its own, since
 * alternatives are never added up (REQ-LCALC-004). The steps of a sequence that differ in nothing
 * but their rate share one damage per discharge.
 */
final class WeaponValues {

  /** The launcher multiplier of a stored entry, whose damage per projectile already carries it. */
  private static final double STORED_LAUNCHER_MULTIPLIER = 1.0d;

  private WeaponValues() {}

  /**
   * Computes one weapon.
   *
   * @param weapon the weapon
   * @return its values
   */
  static @NotNull LoadoutWeaponDto of(@NotNull CountedPart weapon) {
    List<GameItemWeaponMode> modes = weapon.values().fireModes();
    if (modes.isEmpty()) {
      return LoadoutWeaponDto.unknown(weapon.named(), null, 0);
    }
    GameItemWeaponMode first = modes.getFirst();
    int count = (int) modes.stream().mapToInt(GameItemWeaponMode::getModeIndex).distinct().count();
    List<GameItemWeaponMode> others =
        modes.stream().skip(1).filter(mode -> mode.getModeIndex() == first.getModeIndex()).toList();
    if (others.isEmpty()) {
      return ofEntry(weapon, first, first.getFireRate(), count);
    }
    return others.stream().allMatch(other -> differsOnlyInRate(first, other))
        ? ofEntry(weapon, first, null, count)
        : LoadoutWeaponDto.unknown(weapon.named(), first.getModeKind(), count);
  }

  /**
   * Tells whether two entries are steps of one sequence with the same shot.
   *
   * @param first an entry
   * @param other another entry of the same fire mode
   * @return whether the entries agree in everything except their rate
   */
  private static boolean differsOnlyInRate(
      @NotNull GameItemWeaponMode first, @NotNull GameItemWeaponMode other) {
    return first.getModeKind() == WeaponFireModeKind.SEQUENCE
        && first.getAmmunitionRole() == other.getAmmunitionRole()
        && Objects.equals(first.getPellets(), other.getPellets())
        && Objects.equals(first.getFlightDistance(), other.getFlightDistance())
        && Objects.equals(first.getDetails(), other.getDetails());
  }

  /**
   * Computes a weapon from the entry that stands for its first fire mode.
   *
   * @param weapon the weapon
   * @param entry the entry
   * @param storedRate the stored discharges per minute, or {@code null} when no rate holds
   * @param modes how many fire modes the weapon has
   * @return its values
   */
  private static @NotNull LoadoutWeaponDto ofEntry(
      @NotNull CountedPart weapon,
      @NotNull GameItemWeaponMode entry,
      @Nullable Double storedRate,
      int modes) {
    WeaponModeDetails details =
        entry.getDetails() == null ? WeaponModeDetails.NONE : entry.getDetails();
    CraftedValue fireRate = fireRate(weapon, entry.getModeKind(), storedRate);
    NominalProjectile.Values projected =
        projection(
            entry.getModeKind(),
            perProjectile(details.damagePerPellet(), weapon.quality()),
            entry.getPellets(),
            fireRate.value());
    WeaponBurst burst = details.burst();
    return new LoadoutWeaponDto(
        weapon.named(),
        entry.getModeKind(),
        modes,
        projected == null ? null : projected.alpha().value(),
        projected == null ? null : projected.nominalDps().value(),
        projected == null || burst == null
            ? null
            : NominalProjectile.perBurst(projected.alpha(), burst.shotCount()).value(),
        fireRate.value(),
        fireRate.assumptions(),
        entry.getFlightDistance(),
        entry.getModeKind() == WeaponFireModeKind.BEAM ? beam(weapon, entry) : null,
        burst,
        details.charge(),
        details.heat(),
        details.penetration(),
        details.falloff());
  }

  /**
   * Chooses the rate the damage per second is derived at.
   *
   * @param weapon the weapon
   * @param kind the kind of the fire mode that counts
   * @param stored the stored discharges per minute, or {@code null}
   * @return the discharges per minute at the qualities, with the assumptions they rest on
   */
  private static @NotNull CraftedValue fireRate(
      @NotNull CountedPart weapon, @NotNull WeaponFireModeKind kind, @Nullable Double stored) {
    CraftedValue rate = weapon.quality().valueOf(BlueprintStatProperty.WEAPON_FIRE_RATE, stored);
    if (kind != WeaponFireModeKind.SEQUENCE || rate.value() == null) {
      return rate;
    }
    List<ValueAssumption> assumptions = new ArrayList<>(rate.assumptions());
    assumptions.add(ValueAssumption.SEQUENCE_STEP_RATE);
    return new CraftedValue(rate.value(), assumptions);
  }

  /**
   * Derives alpha and the nominal damage per second.
   *
   * @param kind the kind of the fire mode
   * @param damage the damage of one projectile per damage type, or {@code null} when unstated
   * @param projectiles the projectiles per discharge, or {@code null}
   * @param fireRate the discharges per minute, or {@code null}
   * @return the values, or {@code null} for a mode the projection does not model
   */
  private static @Nullable NominalProjectile.Values projection(
      @NotNull WeaponFireModeKind kind,
      @Nullable Map<String, Double> damage,
      @Nullable Integer projectiles,
      @Nullable Double fireRate) {
    boolean modelled =
        switch (kind) {
          case SINGLE, RAPID, BURST, SEQUENCE, PARALLEL -> true;
          case CHARGED, BEAM, CONDITIONAL, SALVAGE_REPAIR, HEALING, GATHERING, TRACTOR, OTHER ->
              false;
        };
    return modelled && damage != null
        ? NominalProjectile.of(
            damage, projectiles, STORED_LAUNCHER_MULTIPLIER, fireRate, null, null)
        : null;
  }

  /**
   * Computes the damage of one projectile per damage type at the qualities.
   *
   * @param stored the stored damage, or {@code null}
   * @param quality what the qualities make of it
   * @return the damage by type, a type {@code null} whose change is unknown, or {@code null} when
   *     the catalogue states no damage
   */
  private static @Nullable Map<String, Double> perProjectile(
      @Nullable DamageByType stored, @NotNull QualityEffect quality) {
    Map<String, Double> stated = DamageValues.channels(stored);
    if (stated == null) {
      return null;
    }
    Map<String, Double> damage = new HashMap<>();
    stated.forEach((type, base) ->
        damage.put(type, quality.valueOf(BlueprintStatProperty.WEAPON_DAMAGE, base).value()));
    return damage;
  }

  private static @NotNull LoadoutBeamDto beam(
      @NotNull CountedPart weapon, @NotNull GameItemWeaponMode entry) {
    return new LoadoutBeamDto(
        weapon
            .quality()
            .valueOf(BlueprintStatProperty.WEAPON_DAMAGE, entry.getDamagePerSecond())
            .value(),
        entry.getFullDamageRange(),
        entry.getZeroDamageRange());
  }
}
