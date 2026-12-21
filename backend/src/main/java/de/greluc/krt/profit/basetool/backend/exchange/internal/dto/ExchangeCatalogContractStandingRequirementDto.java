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
 * A standing a contract requires or excludes (REQ-CATX-021).
 *
 * @param level the layer the requirement sits on
 * @param exclude whether it excludes the standings instead of requiring them
 * @param includePrerequisiteWhenSharing whether a shared contract checks it too
 * @param factionBt the Basetool id of the faction, or {@code null} when it holds none
 * @param factionGuid the GUID of the faction reputation
 * @param scopeGuid the GUID of the reputation scope
 * @param minStandingGuid the GUID of the lowest standing
 * @param maxStandingGuid the GUID of the highest standing
 */
public record ExchangeCatalogContractStandingRequirementDto(
    @Nullable String level,
    @Nullable Boolean exclude,
    @Nullable Boolean includePrerequisiteWhenSharing,
    @Nullable UUID factionBt,
    @Nullable UUID factionGuid,
    @Nullable UUID scopeGuid,
    @Nullable UUID minStandingGuid,
    @Nullable UUID maxStandingGuid) {}
