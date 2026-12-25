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

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One entry of a weapon's fire modes as the loadout calculator reads it (REQ-LCALC-003).
 *
 * @param modeIndex the place of the entry's fire mode among the weapon's
 * @param kind the kind of the fire mode
 * @param ammunitionRole which ammunition it fires, or {@code null}
 * @param pellets the projectiles per discharge, or {@code null}
 * @param fireRate the discharges per minute, or {@code null}
 * @param flightDistance how far a projectile flies in metres, or {@code null}
 * @param damagePerSecond a beam's damage per second, or {@code null}
 * @param fullDamageRange how far a beam deals its full damage in metres, or {@code null}
 * @param zeroDamageRange from where a beam deals none in metres, or {@code null}
 * @param details the damage per type and the timing, or {@code null}
 */
public record WeaponFireMode(
    int modeIndex,
    @NotNull WeaponFireModeKind kind,
    @Nullable WeaponAmmunitionRole ammunitionRole,
    @Nullable Integer pellets,
    @Nullable Double fireRate,
    @Nullable Double flightDistance,
    @Nullable Double damagePerSecond,
    @Nullable Double fullDamageRange,
    @Nullable Double zeroDamageRange,
    @Nullable WeaponModeDetails details) {

  /**
   * Reads a stored entry.
   *
   * @param stored the entry of a catalogue item
   * @return the entry
   */
  @NotNull
  public static WeaponFireMode of(@NotNull GameItemWeaponMode stored) {
    return new WeaponFireMode(
        stored.getModeIndex(),
        stored.getModeKind(),
        stored.getAmmunitionRole(),
        stored.getPellets(),
        stored.getFireRate(),
        stored.getFlightDistance(),
        stored.getDamagePerSecond(),
        stored.getFullDamageRange(),
        stored.getZeroDamageRange(),
        stored.getDetails());
  }

  /**
   * Reads the damage per type and the timing.
   *
   * @return the details, {@link WeaponModeDetails#NONE} for an entry without any
   */
  @NotNull
  public WeaponModeDetails statedDetails() {
    return details == null ? WeaponModeDetails.NONE : details;
  }
}
