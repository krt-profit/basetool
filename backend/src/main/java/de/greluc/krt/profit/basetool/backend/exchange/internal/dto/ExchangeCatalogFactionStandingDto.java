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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One rung of a scope's ladder in the member variant (REQ-CATX-023).
 *
 * @param guid the standing's GUID
 * @param className the record name
 * @param recordName the record's own name
 * @param name the English display name, a game text
 * @param minReputation the reputation at which the standing begins
 * @param gated whether a gate mission is needed to pass beyond it
 * @param driftReputation the reputation it drifts by per drift period
 * @param driftTimeHours the drift period in hours
 */
public record ExchangeCatalogFactionStandingDto(
    @NotNull UUID guid,
    @Nullable String className,
    @Nullable String recordName,
    @Nullable String name,
    @Nullable Long minReputation,
    @Nullable Boolean gated,
    @Nullable Long driftReputation,
    @Nullable Double driftTimeHours) {}
