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
 * One dismantle return of a blueprint row, in the shape of {@code
 * catalog-blueprints.schema.json#/$defs/dismantleReturn} (REQ-CATX-018).
 *
 * @param resourceGuid the {@code ResourceType} GUID, or {@code null}
 * @param commodityBt the Basetool id of the commodity, or {@code null}; always {@code null} in the
 *     public variant
 * @param quantityScu the SCU returned, or {@code null}
 */
public record ExchangeCatalogBlueprintReturnDto(
    @Nullable UUID resourceGuid, @Nullable UUID commodityBt, @Nullable Double quantityScu) {}
