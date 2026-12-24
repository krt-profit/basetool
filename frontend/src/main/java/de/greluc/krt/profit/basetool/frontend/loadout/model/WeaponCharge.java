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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import org.jetbrains.annotations.Nullable;

/**
 * The timing and effect of a charge (REQ-P4K-119); {@code null} for a value that is not stated.
 *
 * @param chargeTime the seconds a full charge takes
 * @param cooldown the seconds after a charged shot
 * @param interpolated whether a partial charge gives a part of the bonus
 * @param fullChargeOnly whether the weapon fires at full charge only
 * @param damageMultiplier the factor of the damage at full charge
 */
@DtoMirror
public record WeaponCharge(
    @Nullable Double chargeTime,
    @Nullable Double cooldown,
    @Nullable Boolean interpolated,
    @Nullable Boolean fullChargeOnly,
    @Nullable Double damageMultiplier) {}
