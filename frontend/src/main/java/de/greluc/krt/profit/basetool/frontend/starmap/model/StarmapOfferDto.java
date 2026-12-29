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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code StarmapOfferDto}: the best offer of a place for a commodity
 * or an item (REQ-MAP-024).
 *
 * @param placeId the starmap object
 * @param price the price in aUEC the places are ranked by, or {@code null} when it is unknown: a
 *     commodity's expected price (REQ-DATA-030), an item's last reported price
 * @param lastPrice the last reported price in aUEC, or {@code null} when it is unknown
 * @param reportedAt when it was reported, or {@code null} when unknown
 * @param age how old the report is
 */
@DtoMirror
public record StarmapOfferDto(
    UUID placeId,
    BigDecimal price,
    BigDecimal lastPrice,
    Instant reportedAt,
    @BackendEnumAsString String age) {}
