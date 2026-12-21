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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The facts of one commodity ({@code material}) the catalogue exchange delivers, each value with
 * its own attested origin; no UEX-only column and no game text other than the display name
 * (REQ-CATX-019, ADR-0344).
 *
 * @param id the Basetool id
 * @param p4kUuid the P4K GUID, or {@code null} for a commodity the P4K does not know
 * @param name the English display name
 * @param type the {@link MaterialType} constant's name ({@code type})
 * @param density the density in grams per cubic centimetre ({@code density_g_per_cc})
 * @param resourceTypeGuid the GUID of the commodity's {@code ResourceType} ({@code
 *     p4k_subtype_uuid})
 * @param refinedCommodityId the Basetool id of the commodity it refines into ({@code
 *     refined_material_id})
 * @param refinedCommodityP4kUuid the P4K GUID of the commodity it refines into, or {@code null}
 * @param resourceGroupId the Basetool id of its resource group ({@code category_id})
 * @param resourceGroups its resource group, then each parent group up to the root
 * @param resourceType the {@code ResourceType} row of {@code resourceTypeGuid}, or {@code null}
 *     when the Basetool holds none
 * @param shown whether an admin keeps the commodity shown and it is not hidden for lack of a source
 * @param p4kDeletedAt when the P4K import last missed the commodity, or {@code null}
 * @param p4kHiddenAt when a review hid the commodity, or {@code null}
 * @param scwikiKnown whether the SC Wiki knows the commodity
 * @param scwikiDeletedAt when the SC Wiki dropped the commodity, or {@code null}
 */
public record CatalogueCommodityFacts(
    @NotNull UUID id,
    @Nullable UUID p4kUuid,
    @NotNull String name,
    @NotNull CatalogueAttested<String> type,
    @NotNull CatalogueAttested<Double> density,
    @NotNull CatalogueAttested<UUID> resourceTypeGuid,
    @NotNull CatalogueAttested<UUID> refinedCommodityId,
    @Nullable UUID refinedCommodityP4kUuid,
    @NotNull CatalogueAttested<UUID> resourceGroupId,
    @NotNull @Unmodifiable List<CatalogueResourceGroupFacts> resourceGroups,
    @Nullable CatalogueResourceTypeFacts resourceType,
    boolean shown,
    @Nullable Instant p4kDeletedAt,
    @Nullable Instant p4kHiddenAt,
    boolean scwikiKnown,
    @Nullable Instant scwikiDeletedAt) {

  /** Copies the resource groups. */
  public CatalogueCommodityFacts {
    resourceGroups = List.copyOf(resourceGroups);
  }
}
