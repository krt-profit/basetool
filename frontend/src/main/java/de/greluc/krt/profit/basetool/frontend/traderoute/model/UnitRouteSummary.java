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
import de.greluc.krt.profit.basetool.frontend.kernel.model.OrgUnitReferenceDto;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code UnitRouteSummary}: a unit route as the list shows it.
 *
 * @param id its id
 * @param unit the unit that keeps it
 * @param contributorName what the member who added it is called; {@code null} once the account is
 *     gone
 * @param own whether the member added it
 * @param manageable whether the member may rename, update and delete it (REQ-TRADE-095)
 * @param name what the unit calls it
 * @param note the note the unit reads
 * @param title its stops in order
 * @param stops how many stops it has
 * @param ships how many ships fly it
 * @param profit its profit in aUEC when it was stored
 * @param seconds its duration then; {@code null} when unknown
 * @param profitPerHour its profit per hour then; {@code null} when unknown
 * @param cautiousProfit its profit with the safety margin (REQ-TRADE-200)
 * @param cautiousProfitPerHour that profit per hour, or {@code null} when unknown
 * @param labelVersion the counter of name and note
 * @param contentVersion the counter of request and stops
 * @param snapshotAt when request and stops were stored
 */
@DtoMirror
public record UnitRouteSummary(
    UUID id,
    OrgUnitReferenceDto unit,
    String contributorName,
    boolean own,
    boolean manageable,
    String name,
    String note,
    String title,
    int stops,
    int ships,
    BigDecimal profit,
    Double seconds,
    BigDecimal profitPerHour,
    BigDecimal cautiousProfit,
    BigDecimal cautiousProfitPerHour,
    long labelVersion,
    long contentVersion,
    Instant snapshotAt) {}
