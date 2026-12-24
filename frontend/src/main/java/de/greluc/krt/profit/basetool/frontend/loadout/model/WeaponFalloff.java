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
 * How the damage of one projectile falls off with the distance, per damage type and before any
 * multiplier (REQ-P4K-119); {@code null} for a part that is not stated.
 *
 * @param minDistance the distance in metres from which the damage falls
 * @param perMeter the damage lost per metre
 * @param minDamage the damage that is always left
 */
@DtoMirror
public record WeaponFalloff(
    @Nullable DamageByType minDistance,
    @Nullable DamageByType perMeter,
    @Nullable DamageByType minDamage) {}
