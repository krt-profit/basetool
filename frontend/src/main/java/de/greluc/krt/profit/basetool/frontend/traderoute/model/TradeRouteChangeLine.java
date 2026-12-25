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
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code TradeRouteChangeLine}: what an edit did to one purchase and
 * its sale.
 *
 * @param status what became of it
 * @param commodityId the commodity
 * @param commodityName its name
 * @param buyTerminalId where it is bought
 * @param buyTerminalName that terminal's name
 * @param sellTerminalId where it is sold
 * @param sellTerminalName that terminal's name
 * @param scuBefore how much all ships carried before
 * @param scuAfter how much they carry now
 * @param scuPerShipBefore how much each ship carried before
 * @param scuPerShipAfter how much each ship carries now
 */
@DtoMirror
public record TradeRouteChangeLine(
    @BackendEnumAsString String status,
    UUID commodityId,
    String commodityName,
    UUID buyTerminalId,
    String buyTerminalName,
    UUID sellTerminalId,
    String sellTerminalName,
    int scuBefore,
    int scuAfter,
    List<Integer> scuPerShipBefore,
    List<Integer> scuPerShipAfter) {}
