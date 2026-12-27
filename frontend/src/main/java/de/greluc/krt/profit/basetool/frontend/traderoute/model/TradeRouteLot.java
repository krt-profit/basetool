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
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code TradeRouteLot}: cargo of one commodity bought at one stop
 * and sold at a later one.
 *
 * @param commodityId the commodity
 * @param buyStop the position of the stop it is bought at
 * @param sellStop the position of the stop it is sold at
 * @param scuPerShip how much each ship carries, in the order of the ships
 * @param purchasePrice the price per SCU paid
 * @param salePrice the price per SCU received
 */
@DtoMirror
public record TradeRouteLot(
    UUID commodityId,
    int buyStop,
    int sellStop,
    List<Integer> scuPerShip,
    BigDecimal purchasePrice,
    BigDecimal salePrice) {}
