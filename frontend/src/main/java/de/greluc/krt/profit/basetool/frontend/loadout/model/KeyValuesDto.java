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
 * The values a line about a loadout names (REQ-LOADOUT-035, REQ-MISSION-039).
 *
 * @param nominalDps the damage per second of the weapons that fire projectiles, or {@code null}
 *     without one
 * @param beamDps the damage per second of the beam weapons, or {@code null} without one
 * @param shieldCapacity the installed shield capacity, or {@code null} without a shield
 * @param missiles the damage of every mounted missile, or {@code null} without one
 * @param quantumSpeed the speed of the quantum drive in metres per second, or {@code null} when
 *     there is none or it is unknown
 * @param cargo the normal cargo hold in SCU, or {@code null} without a grid
 */
@DtoMirror
public record KeyValuesDto(
    @Nullable LoadoutSumDto<Channels> nominalDps,
    @Nullable LoadoutSumDto<Double> beamDps,
    @Nullable LoadoutSumDto<Double> shieldCapacity,
    @Nullable LoadoutSumDto<Channels> missiles,
    @Nullable Double quantumSpeed,
    @Nullable LoadoutSumDto<Double> cargo) {}
