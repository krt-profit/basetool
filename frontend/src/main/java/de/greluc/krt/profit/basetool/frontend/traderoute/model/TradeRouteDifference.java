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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.math.BigDecimal;

/**
 * Frontend mirror of the backend {@code TradeRouteDifference}: a value of a stored route beside
 * today's (REQ-TRADE-085).
 *
 * @param before the stored value, or {@code null} when it was unknown
 * @param now today's value, or {@code null} when it is unknown
 * @param difference today's value less the stored one, or {@code null} without both
 * @param percent the difference in percent of the stored value, or {@code null} without both or
 *     when the stored value is zero
 */
@DtoMirror
public record TradeRouteDifference(
    BigDecimal before, BigDecimal now, BigDecimal difference, BigDecimal percent) {}
