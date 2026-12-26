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

import lombok.With;
import org.jetbrains.annotations.Nullable;

/**
 * What a fire-mode entry states besides its base values, for the loadout calculator (REQ-P4K-119);
 * {@code null} for a part that is not stated or does not apply to the mode.
 *
 * @param damagePerPellet the damage of one projectile per damage type, with the launcher's and a
 *     full charge's multiplier
 * @param burst the timing of the burst the mode fires
 * @param charge the charge of a charged mode
 * @param heat the heat and spin-up of the action that fires, a charged mode's shot included
 * @param penetration the penetration of the projectile
 * @param falloff the damage falloff of the projectile, {@code null} for one that keeps its damage
 * @param sequence the steps of the fire sequence that fire this shot, {@code null} for another mode
 */
public record WeaponModeDetails(
    @Nullable DamageByType damagePerPellet,
    @Nullable WeaponBurst burst,
    @Nullable WeaponCharge charge,
    @Nullable WeaponHeat heat,
    @Nullable WeaponPenetration penetration,
    @Nullable WeaponFalloff falloff,
    @With @Nullable WeaponSequence sequence) {

  /** The details of an entry that states none. */
  public static final WeaponModeDetails NONE =
      new WeaponModeDetails(null, null, null, null, null, null, null);
}
