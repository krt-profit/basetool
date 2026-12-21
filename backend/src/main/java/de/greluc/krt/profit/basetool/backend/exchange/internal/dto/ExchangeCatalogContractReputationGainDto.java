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
 * Reputation a contract grants (REQ-CATX-021).
 *
 * @param factionBt the Basetool id of the faction, or {@code null} when it holds none
 * @param factionGuid the GUID of the faction reputation
 * @param scopeGuid the GUID of the reputation scope
 * @param amount the amount
 */
public record ExchangeCatalogContractReputationGainDto(
    @Nullable UUID factionBt,
    @Nullable UUID factionGuid,
    @Nullable UUID scopeGuid,
    @Nullable Long amount) {}
