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
 * One ingredient of a recipe group, in the shape of {@code
 * catalog-blueprints.schema.json#/$defs/ingredient} (REQ-CATX-018).
 *
 * @param kind {@code RESOURCE} or {@code ITEM}
 * @param resourceGuid the {@code ResourceType} GUID of a resource, or {@code null}
 * @param itemGuid the entity GUID of an item, or {@code null}
 * @param commodityBt the Basetool id of the commodity, or {@code null}; always {@code null} in the
 *     public variant
 * @param itemBt the Basetool id of the item, or {@code null}; always {@code null} in the public
 *     variant
 * @param quantityScu the SCU of a resource, or {@code null}
 * @param quantityUnits the units of an item, or {@code null}
 * @param minQuality the minimum quality, or {@code null}
 */
public record ExchangeCatalogBlueprintIngredientDto(
    @NotNull String kind,
    @Nullable UUID resourceGuid,
    @Nullable UUID itemGuid,
    @Nullable UUID commodityBt,
    @Nullable UUID itemBt,
    @Nullable Double quantityScu,
    @Nullable Integer quantityUnits,
    @Nullable Integer minQuality) {}
