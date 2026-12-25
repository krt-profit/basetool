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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Replaces a member's own stop overheads and convoy surcharges; a kind left out takes the default.
 *
 * @param version the version the member last saw
 * @param stopOverheads the overheads
 * @param convoySurcharges the surcharges
 */
public record StopOverheadsUpdateRequest(
    @NotNull Long version,
    @NotNull @Valid KindMinutes stopOverheads,
    @NotNull @Valid KindMinutes convoySurcharges) {}
