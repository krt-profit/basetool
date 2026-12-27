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
 * Frontend mirror of the backend {@code FlightHistoryLine}: an ended flight in the member's list
 * (REQ-TRADE-150). Amounts are aUEC.
 *
 * @param id the entry
 * @param title the stop sequence
 * @param sourceKind what the flight was started from
 * @param outcome how it ended
 * @param stopReached the stop the convoy was at or left last, counted from one
 * @param stops how many stops the route had, a round trip's return included
 * @param ships how many ships flew
 * @param earned the profit of what was sold
 * @param planned the profit planned at the start
 * @param endedAt when it ended
 */
@DtoMirror
public record FlightHistoryLine(
    UUID id,
    String title,
    @BackendEnumAsString String sourceKind,
    @BackendEnumAsString String outcome,
    int stopReached,
    int stops,
    int ships,
    BigDecimal earned,
    BigDecimal planned,
    Instant endedAt) {}
