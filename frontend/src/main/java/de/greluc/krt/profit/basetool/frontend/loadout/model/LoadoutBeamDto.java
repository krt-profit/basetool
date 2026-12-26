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
 * What a beam weapon deals, as the catalogue states it (REQ-LCALC-003); {@code null} for a value it
 * does not state.
 *
 * @param damagePerSecond the damage per second, at the qualities of a crafted weapon
 * @param fullDamageRange the distance in metres up to which it deals its full damage
 * @param zeroDamageRange the distance in metres from which it deals none
 */
@DtoMirror
public record LoadoutBeamDto(
    @Nullable Double damagePerSecond,
    @Nullable Double fullDamageRange,
    @Nullable Double zeroDamageRange) {}
