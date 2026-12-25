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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.time.Instant;
import org.jetbrains.annotations.NotNull;

/**
 * The open reports of one value, for administrators (REQ-LCALC-010).
 *
 * @param reported the value
 * @param shipTypeName the name of the ship type
 * @param openReports the number of open reports
 * @param firstReportedAt when the first of them was made
 */
public record ReportedValueDto(
    @NotNull ReportedValue reported,
    @NotNull String shipTypeName,
    long openReports,
    @NotNull Instant firstReportedAt) {}
