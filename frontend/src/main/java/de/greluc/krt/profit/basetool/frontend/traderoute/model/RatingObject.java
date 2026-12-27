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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code RatingObject}: what a report rates: a place, a terminal, or
 * a commodity on one side of a terminal (REQ-TRADE-115).
 *
 * @param scale the scale
 * @param placeId the starmap object of the place, for danger only
 * @param terminalId the terminal, for bugs and availability
 * @param commodityId the commodity, for availability only
 * @param side the terminal's side, for availability only: its stock is on the purchase side
 */
@DtoMirror
public record RatingObject(
    @BackendEnumAsString String scale,
    UUID placeId,
    UUID terminalId,
    UUID commodityId,
    @BackendEnumAsString String side) {}
