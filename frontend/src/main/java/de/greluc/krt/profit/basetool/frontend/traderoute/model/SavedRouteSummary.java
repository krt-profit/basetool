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
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code SavedRouteSummary}: a saved route as the list shows it.
 *
 * @param id its id
 * @param name what the member calls it
 * @param note the member's note
 * @param title its stops in order
 * @param stops how many stops it has
 * @param ships how many ships fly it
 * @param profit its profit in aUEC when it was last computed
 * @param seconds its duration then; {@code null} when unknown
 * @param profitPerHour its profit per hour then; {@code null} when unknown
 * @param cautiousProfit its profit with the safety margin (REQ-TRADE-200)
 * @param cautiousProfitPerHour that profit per hour, or {@code null} when unknown
 * @param labelVersion the counter of name and note
 * @param contentVersion the counter of request and stops
 * @param createdAt when it was saved
 * @param lastOpenedAt when it was last opened; orders the list
 * @param lastOpen how much of it still stood then (REQ-TRADE-107)
 * @param snapshotAt when its stops and figures were stored
 */
@DtoMirror
public record SavedRouteSummary(
    UUID id,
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
    Instant createdAt,
    Instant lastOpenedAt,
    @BackendEnumAsString String lastOpen,
    Instant snapshotAt) {}
