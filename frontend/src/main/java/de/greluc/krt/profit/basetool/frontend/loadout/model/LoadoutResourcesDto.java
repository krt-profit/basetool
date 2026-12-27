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
import org.jetbrains.annotations.Nullable;

/**
 * The installed power and cooling and the cargo hold of a loadout (REQ-LCALC-003).
 *
 * @param power the power generated and drawn
 * @param cooling the coolant generated and drawn
 * @param powerPools the power pools of the ship, or {@code null} when unknown
 * @param cargo the normal cargo hold in SCU, without workbenches and mined goods, or {@code null}
 *     without a cargo grid
 */
@DtoMirror
public record LoadoutResourcesDto(
    @NotNull LoadoutFlowsDto power,
    @NotNull LoadoutFlowsDto cooling,
    @Nullable ShipPowerPools powerPools,
    @Nullable LoadoutSumDto<Double> cargo) {}
