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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A commodity of the member variant, in the shape of {@code
 * catalog-commodities.schema.json#/$defs/member} (REQ-CATX-019).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID, or {@code null} for a row the P4K does not know
 * @param retired why the leading source retired the row, or {@code null}
 * @param visibleInBasetool whether the Basetool shows the row: shown and not retired
 * @param sources the game sources that know the row, {@code UNKNOWN} alone when none does
 * @param name the English display name
 * @param type {@code RAW}, {@code REFINED} or {@code NO_REFINE}, or {@code null}
 * @param density the density in grams per cubic centimetre, or {@code null}
 * @param resourceTypeGuid the GUID of the commodity's {@code ResourceType}, or {@code null}
 * @param refinedCommodityBt the Basetool id of the commodity it refines into, or {@code null}
 * @param refinedCommodityGuid the P4K GUID of the commodity it refines into, or {@code null}
 * @param resourceGroups its resource group, then each parent group up to the root
 * @param resourceType the commodity's resource type with its cargo containers, or {@code null}
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogCommodityDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    boolean visibleInBasetool,
    @NotNull @Unmodifiable List<String> sources,
    @NotNull String name,
    @Nullable String type,
    @Nullable Double density,
    @Nullable UUID resourceTypeGuid,
    @Nullable UUID refinedCommodityBt,
    @Nullable UUID refinedCommodityGuid,
    @NotNull @Unmodifiable List<ExchangeCatalogResourceGroupDto> resourceGroups,
    @Nullable ExchangeCatalogResourceTypeDto resourceType,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogCommodityDto {
    sources = List.copyOf(sources);
    resourceGroups = List.copyOf(resourceGroups);
    corrections = List.copyOf(corrections);
  }
}
