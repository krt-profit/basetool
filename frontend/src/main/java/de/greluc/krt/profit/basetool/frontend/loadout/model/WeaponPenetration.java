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
 * How deep a projectile penetrates (REQ-P4K-119); {@code null} for a value that is not stated.
 *
 * @param baseDistance the base penetration distance
 * @param nearRadius the radius of the penetration at its start
 * @param farRadius the radius of the penetration at its end
 * @param maxThickness the thickest surface the projectile pierces
 */
@DtoMirror
public record WeaponPenetration(
    @Nullable Double baseDistance,
    @Nullable Double nearRadius,
    @Nullable Double farRadius,
    @Nullable Double maxThickness) {}
