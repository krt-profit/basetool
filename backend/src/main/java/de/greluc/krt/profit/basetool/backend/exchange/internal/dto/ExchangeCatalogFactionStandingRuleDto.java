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
import org.jetbrains.annotations.Nullable;

/**
 * A threshold of a faction: a standing of a scope (REQ-CATX-023).
 *
 * @param sourceType the game's source of the reputation the rule reads
 * @param scopeGuid the scope's GUID
 * @param standingGuid the standing's GUID
 */
public record ExchangeCatalogFactionStandingRuleDto(
    @Nullable String sourceType, @Nullable UUID scopeGuid, @Nullable UUID standingGuid) {}
