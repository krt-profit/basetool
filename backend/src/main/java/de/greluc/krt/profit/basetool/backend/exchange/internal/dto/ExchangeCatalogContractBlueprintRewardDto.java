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
 * A blueprint pool a contract rewards from (REQ-CATX-021).
 *
 * @param poolBt the Basetool id of the pool, or {@code null} when it holds none
 * @param poolGuid the GUID of the pool
 * @param source what the reward belongs to, e.g. {@code result}
 * @param chance the chance of the reward
 */
public record ExchangeCatalogContractBlueprintRewardDto(
    @Nullable UUID poolBt,
    @Nullable UUID poolGuid,
    @Nullable String source,
    @Nullable Double chance) {}
