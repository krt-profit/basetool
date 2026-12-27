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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code TradeRouteTrade}: what a route buys or sells of one
 * commodity at a stop.
 *
 * @param commodityId the commodity
 * @param commodityName its name
 * @param side whether it is bought or sold
 * @param scu how much all ships trade together
 * @param scuPerShip how much each ship trades, in the order of the ships
 * @param price the expected price per SCU, or the paid one once it is traded
 * @param cautiousPrice the price per SCU with the safety margin
 * @param lastPrice the price per SCU last reported when the route was computed
 * @param offeredScu the stock or the demand, or {@code null} when the demand is unknown
 * @param age the age band of the price
 * @param reportedAt when the price was reported
 * @param likely whether the stock or the demand is probably there (REQ-TRADE-005)
 * @param availability how reliable the members found the shown stock or demand, or {@code null}
 *     without a report
 * @param priceRange between which prices it moved, or {@code null} where the answer tells none
 */
@DtoMirror
public record TradeRouteTrade(
    UUID commodityId,
    String commodityName,
    @BackendEnumAsString String side,
    int scu,
    List<Integer> scuPerShip,
    BigDecimal price,
    BigDecimal cautiousPrice,
    BigDecimal lastPrice,
    Integer offeredScu,
    @BackendEnumAsString String age,
    Instant reportedAt,
    boolean likely,
    RatingAggregate availability,
    TradeRoutePriceRange priceRange) {}
