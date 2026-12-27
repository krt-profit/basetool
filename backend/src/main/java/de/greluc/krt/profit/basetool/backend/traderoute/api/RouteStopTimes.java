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

import jakarta.validation.Valid;
import org.jetbrains.annotations.NotNull;

/**
 * The stop times a route is computed with instead of the member's own (REQ-TRADE-097). A kind left
 * out takes the default.
 *
 * @param stopOverheads the overheads
 * @param convoySurcharges the surcharges of further ships
 */
public record RouteStopTimes(
    @NotNull @Valid KindMinutes stopOverheads, @NotNull @Valid KindMinutes convoySurcharges) {

  /** Fills in what is left out. */
  public RouteStopTimes {
    stopOverheads = stopOverheads == null ? KindMinutes.NONE : stopOverheads;
    convoySurcharges = convoySurcharges == null ? KindMinutes.NONE : convoySurcharges;
  }
}
