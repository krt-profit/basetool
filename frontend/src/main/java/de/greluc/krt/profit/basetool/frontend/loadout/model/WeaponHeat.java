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
 * The heat and spin-up of a fire mode (REQ-P4K-119); {@code null} for a value that is not stated.
 *
 * @param heatPerShot the heat one discharge adds, as the game states it
 * @param spinUpTime the spin-up time of a rapid mode, as the game states it
 * @param spinDownTime the spin-down time of a rapid mode, as the game states it
 * @param fireDuringSpinUp whether a rapid mode fires while it spins up
 */
@DtoMirror
public record WeaponHeat(
    @Nullable Double heatPerShot,
    @Nullable Double spinUpTime,
    @Nullable Double spinDownTime,
    @Nullable Boolean fireDuringSpinUp) {}
