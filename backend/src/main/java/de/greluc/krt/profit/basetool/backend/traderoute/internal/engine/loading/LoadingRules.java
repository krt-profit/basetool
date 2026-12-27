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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading;

import org.jetbrains.annotations.NotNull;

/**
 * The values loading jobs are computed with (REQ-TRADE-015).
 *
 * @param loading the seconds of an automatic loading job
 * @param unloading the seconds of an automatic unloading job
 * @param fee the aUEC of an automatic job
 * @param defaults whether the times are defaults because the game's are not imported
 * @param elevatorSecondsPerBox the seconds a box takes at a freight elevator
 * @param dockSecondsPerTransfer the seconds a job takes at a loading dock
 */
public record LoadingRules(
    @NotNull BoxRate loading,
    @NotNull BoxRate unloading,
    @NotNull BoxRate fee,
    boolean defaults,
    int elevatorSecondsPerBox,
    int dockSecondsPerTransfer) {}
