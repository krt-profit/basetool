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
import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SequenceDps;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponBurst;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponModeDetails;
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
 * but their rate share one damage per discharge, and the whole sequence has one damage per second
 * ({@link SequenceDps}).
 */
final class WeaponValues {

  private WeaponValues() {}

  /**
   * Computes one weapon.
   *
   * @param weapon the weapon
   * @return its values
   */
  static @NotNull LoadoutWeaponDto of(@NotNull CountedPart weapon) {
    List<WeaponFireMode> modes = weapon.values().fireModes();
    if (modes.isEmpty()) {
      return LoadoutWeaponDto.unknown(weapon.named(), null, 0);
    }
    WeaponFireMode first = modes.getFirst();
    int count = (int) modes.stream().mapToInt(WeaponFireMode::modeIndex).distinct().count();
    List<WeaponFireMode> entries =
        modes.stream().filter(mode -> mode.modeIndex() == first.modeIndex()).toList();
    LoadoutWeaponDto values = ofEntries(weapon, entries, count);
    return first.kind() == WeaponFireModeKind.SEQUENCE
        ? withSequenceDps(values, weapon, entries)
        : values;
  }

  /**
   * Computes a weapon from the shot the entries of its first fire mode share.
   *
   * @param weapon the weapon
   * @param entries the entries of its first fire mode
   * @param modes how many fire modes the weapon has
   * @return its values, unknown when the entries are alternatives
   */
  private static @NotNull LoadoutWeaponDto ofEntries(
      @NotNull CountedPart weapon, @NotNull List<WeaponFireMode> entries, int modes) {
    WeaponFireMode first = entries.getFirst();
    if (entries.size() == 1) {
      return ofEntry(weapon, first, first.fireRate(), modes);
    }
    return entries.stream().skip(1).allMatch(other -> differsOnlyInRate(first, other))
        ? ofEntry(weapon, first, null, modes)
        : LoadoutWeaponDto.unknown(weapon.named(), first.kind(), modes);
  }

  /**
   * Gives a weapon the damage per second of its whole fire sequence.
   *
   * @param values the values of the weapon
   * @param weapon the weapon
   * @param entries the entries of the sequence
   * @return the values, without a damage per second when the formula gives none
   */
  private static @NotNull LoadoutWeaponDto withSequenceDps(
      @NotNull LoadoutWeaponDto values,
      @NotNull CountedPart weapon,
      @NotNull List<WeaponFireMode> entries) {
    NominalProjectile.Channels perSecond =
        SequenceDps.of(
            entries,
            entries.getFirst().modeIndex(),
            damage -> damageAtQuality(damage, weapon.quality()));
    return values
        .withNominalDps(perSecond)
        .withNominalDpsAssumptions(
            perSecond == null ? List.of() : List.of(ValueAssumption.SEQUENCE_TIMING));
  }

  /**
   * Tells whether two entries are steps of one sequence with the same shot.
   *
   * @param first an entry
   * @param other another entry of the same fire mode
   * @return whether the entries agree in everything except their rate and their steps
   */
  private static boolean differsOnlyInRate(
      @NotNull WeaponFireMode first, @NotNull WeaponFireMode other) {
    return first.kind() == WeaponFireModeKind.SEQUENCE
        && first.ammunitionRole() == other.ammunitionRole()
        && Objects.equals(first.pellets(), other.pellets())
        && Objects.equals(first.flightDistance(), other.flightDistance())
        && first
            .statedDetails()
            .withSequence(null)
            .equals(other.statedDetails().withSequence(null));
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
      @NotNull WeaponFireMode entry,
      @Nullable Double storedRate,
      int modes) {
    WeaponModeDetails details = entry.statedDetails();
    CraftedValue fireRate =
        weapon.quality().valueOf(BlueprintStatProperty.WEAPON_FIRE_RATE, storedRate);
    NominalProjectile.Values projected =
        projection(
            entry.kind(),
            perProjectile(details.damagePerPellet(), weapon.quality()),
            entry.pellets(),
            fireRate.value());
    WeaponBurst burst = details.burst();
    return new LoadoutWeaponDto(
        weapon.named(),
        entry.kind(),
        modes,
        projected == null ? null : projected.alpha().value(),
        projected == null ? null : projected.nominalDps().value(),
        fireRate.assumptions(),
        projected == null || burst == null
            ? null
            : NominalProjectile.perBurst(projected.alpha(), burst.shotCount()).value(),
        fireRate.value(),
        fireRate.assumptions(),
        entry.flightDistance(),
        entry.kind() == WeaponFireModeKind.BEAM ? beam(weapon, entry) : null,
        burst,
        details.charge(),
        details.heat(),
        details.penetration(),
        details.falloff());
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
        ? NominalProjectile.ofStored(damage, projectiles, fireRate)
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
    return stored == null ? null : stored.channels(damage -> damageAtQuality(damage, quality));
  }

  private static @Nullable Double damageAtQuality(
      @Nullable Double damage, @NotNull QualityEffect quality) {
    return quality.valueOf(BlueprintStatProperty.WEAPON_DAMAGE, damage).value();
  }

  private static @NotNull LoadoutBeamDto beam(
      @NotNull CountedPart weapon, @NotNull WeaponFireMode entry) {
    return new LoadoutBeamDto(
        damageAtQuality(entry.damagePerSecond(), weapon.quality()),
        entry.fullDamageRange(),
        entry.zeroDamageRange());
  }
}
