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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flown;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A flight an edit starts from (REQ-TRADE-145).
 *
 * @param flightId the flight
 * @param routeCounter the counter of its stops, its plan and its marks
 * @param dataVersion the data its plan was computed on
 * @param state how the flight stands
 */
public record FlightBase(
    @NotNull UUID flightId,
    long routeCounter,
    @NotNull String dataVersion,
    @NotNull FlightState state) {}
