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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import de.greluc.krt.profit.basetool.backend.kernel.DtoConstraints;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Replaces the marks of a flight (REQ-TRADE-141).
 *
 * @param marks all marks; one at a done stop only when the flight has it already
 * @param routeCounter the counter of the flight's route the caller sees
 */
public record FlightMarksRequest(
    @NotNull @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED)
        List<@NotNull @Valid RouteMark> marks,
    @NotNull @Min(0) Long routeCounter) {}
