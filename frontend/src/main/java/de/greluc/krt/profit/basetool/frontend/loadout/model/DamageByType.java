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
 * A damage in damage points, one amount per damage type; {@code null} for a type that is not
 * stated.
 *
 * @param physical the physical damage
 * @param energy the energy damage
 * @param distortion the distortion damage
 * @param thermal the thermal damage
 * @param biochemical the biochemical damage
 * @param stun the stun damage
 */
@DtoMirror
public record DamageByType(
    @Nullable Double physical,
    @Nullable Double energy,
    @Nullable Double distortion,
    @Nullable Double thermal,
    @Nullable Double biochemical,
    @Nullable Double stun) {}
