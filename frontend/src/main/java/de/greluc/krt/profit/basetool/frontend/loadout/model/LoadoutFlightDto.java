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
 * The limits of the mounted flight controller (REQ-LCALC-003), {@code null} for one that is
 * unknown; speeds in metres per second, rotation in degrees per second without boost.
 *
 * @param part the flight controller with its slot
 * @param scmSpeed the highest speed in the {@code SCM} mode
 * @param navSpeed the highest speed in the {@code NAV} mode
 * @param boostSpeedForward the highest speed while boosting forward
 * @param boostSpeedBackward the highest speed while boosting backward
 * @param pitch the highest pitch rate
 * @param yaw the highest yaw rate
 * @param roll the highest roll rate
 */
@DtoMirror
public record LoadoutFlightDto(
    @NotNull SlotPartDto part,
    @Nullable Double scmSpeed,
    @Nullable Double navSpeed,
    @Nullable Double boostSpeedForward,
    @Nullable Double boostSpeedBackward,
    @Nullable Double pitch,
    @Nullable Double yaw,
    @Nullable Double roll) {}
