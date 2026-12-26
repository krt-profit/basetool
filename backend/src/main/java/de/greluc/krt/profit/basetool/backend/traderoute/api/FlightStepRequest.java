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

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Moves a flight one step (REQ-TRADE-138). A step is twice the position of a stop, counted from
 * zero, and one more on the leg after it.
 *
 * @param fromStep the step the caller sees
 * @param toStep the step to take: the next one, or on a leg the one before
 * @param stepCounter the counter of the steps the caller sees
 */
public record FlightStepRequest(
    @NotNull @Min(0) Integer fromStep,
    @NotNull @Min(0) Integer toStep,
    @NotNull @Min(0) Integer stepCounter) {}
