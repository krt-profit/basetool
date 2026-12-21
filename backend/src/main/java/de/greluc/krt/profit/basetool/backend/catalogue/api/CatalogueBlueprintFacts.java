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

/**
 * The facts of one blueprint the catalogue exchange delivers, each value with its own attested
 * origin; game texts other than the display name are not among them (REQ-CATX-018, ADR-0344).
 *
 * @param id the Basetool id
 * @param p4kUuid the P4K GUID, or {@code null} for a blueprint the P4K does not know
 * @param key the record's class name, or the SC Wiki's key of a blueprint the P4K does not know
 *     ({@code scwiki_key})
 * @param name the English display name of the produced item ({@code output_name}), or {@code null}
 * @param itemId the produced item's Basetool id ({@code output_item_id})
 * @param itemGuid the produced item's P4K GUID ({@code produced_item_guid})
 * @param categoryId the blueprint category's Basetool id ({@code category_id})
 * @param categoryP4kUuid the blueprint category's P4K GUID, or {@code null}
 * @param craftTimeSeconds the craft time in seconds ({@code craft_time_seconds})
 * @param availableByDefault whether every player holds the blueprint ({@code
 *     is_available_by_default})
 * @param dismantleTimeSeconds the dismantle time in seconds ({@code dismantle_time_seconds})
 * @param dismantleEfficiency the dismantle efficiency ({@code dismantle_efficiency})
 * @param p4kDeletedAt when the P4K import last missed the blueprint, or {@code null}
 * @param p4kHiddenAt when a review hid the blueprint, or {@code null}
 * @param scwikiKnown whether the SC Wiki knows the blueprint
 * @param scwikiDeletedAt when the SC Wiki dropped the blueprint, or {@code null}
 * @param recipe the stored recipe ({@code requirement_groups}), its value {@code null} without one
 * @param dismantleReturns the dismantle returns ({@code dismantle_returns}), in stored order
 */
public record CatalogueBlueprintFacts(
    @NotNull UUID id,
    @Nullable UUID p4kUuid,
    @NotNull CatalogueAttested<String> key,
    @Nullable String name,
    @NotNull CatalogueAttested<UUID> itemId,
    @NotNull CatalogueAttested<UUID> itemGuid,
    @NotNull CatalogueAttested<UUID> categoryId,
    @Nullable UUID categoryP4kUuid,
    @NotNull CatalogueAttested<Integer> craftTimeSeconds,
    @NotNull CatalogueAttested<Boolean> availableByDefault,
    @NotNull CatalogueAttested<Integer> dismantleTimeSeconds,
    @NotNull CatalogueAttested<Double> dismantleEfficiency,
    @Nullable Instant p4kDeletedAt,
    @Nullable Instant p4kHiddenAt,
    boolean scwikiKnown,
    @Nullable Instant scwikiDeletedAt,
    @NotNull CatalogueAttested<CatalogueBlueprintRecipeFacts> recipe,
    @NotNull CatalogueAttested<List<CatalogueBlueprintRecipeFacts.Return>> dismantleReturns) {}
