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
 * The facts of one shop the member variant of the catalogue exchange delivers; no UEX terminal link
 * and no price (REQ-CATX-027). A shop's names are names of containers and entities, no game text.
 *
 * @param id the Basetool id
 * @param p4kUuid the GUID the P4K machinery keys the shop by, a name-based UUID of its key
 * @param key the shop's key, the CryGUID chain down to the shop entity
 * @param entityGuid the CryGUID of the shop entity, or {@code null}
 * @param entityName the name of the shop entity, or {@code null}
 * @param registryName the registry's shop name, or {@code null}
 * @param starSystem the star system whose registry holds the shop, or {@code null}
 * @param locationName the location container the starmap link goes by, or {@code null}
 * @param kind the name of the shop kind, or {@code null}
 * @param brand the brand folder, or {@code null}
 * @param commodityExchange whether the shop is a commodity exchange or terminal
 * @param inventory the stem of the inventory file, or {@code null} while the item list is unknown
 * @param starmapObjectId the Basetool id of the starmap object at the location, or {@code null}
 * @param starmapObjectP4kUuid that object's P4K GUID, or {@code null}
 * @param items the items the shop's list names, ordered by item GUID, or {@code null} while the
 *     list is unknown
 * @param p4kDeletedAt when the P4K import last missed the shop, or {@code null}
 * @param p4kHiddenAt when a P4K review hid the shop, or {@code null}
 */
public record CatalogueShopFacts(
    @NotNull UUID id,
    @NotNull UUID p4kUuid,
    @NotNull String key,
    @Nullable UUID entityGuid,
    @Nullable String entityName,
    @Nullable String registryName,
    @Nullable String starSystem,
    @Nullable String locationName,
    @Nullable String kind,
    @Nullable String brand,
    boolean commodityExchange,
    @Nullable String inventory,
    @Nullable UUID starmapObjectId,
    @Nullable UUID starmapObjectP4kUuid,
    @Nullable @Unmodifiable List<Item> items,
    @Nullable Instant p4kDeletedAt,
    @Nullable Instant p4kHiddenAt) {

  /** Copies the item list. */
  public CatalogueShopFacts {
    items = items == null ? null : List.copyOf(items);
  }

  /**
   * One item a shop's list names.
   *
   * @param itemId the Basetool id of the item, a row of the items domain
   * @param itemP4kUuid the item's P4K GUID, or {@code null}
   */
  public record Item(@NotNull UUID itemId, @Nullable UUID itemP4kUuid) {}
}
