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
import org.jetbrains.annotations.NotNull;

/**
 * The values of a loadout (REQ-LCALC-003). A value no rule is evidenced for has no field.
 *
 * @param damage the weapons and missiles
 * @param defence the shields, the armour and the hull
 * @param resources the power, cooling and cargo
 * @param travel the flight, quantum and signature values
 */
@DtoMirror
public record LoadoutValuesDto(
    @NotNull LoadoutDamageDto damage,
    @NotNull LoadoutDefenceDto defence,
    @NotNull LoadoutResourcesDto resources,
    @NotNull LoadoutTravelDto travel) {}
