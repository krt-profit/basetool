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
 * A shop of the member variant, the only variant of the shops domain, in the shape of {@code
 * catalog-shops.schema.json#/$defs/member}; no UEX terminal link and no price (REQ-CATX-027).
 *
 * @param bt the Basetool id
 * @param guid the GUID the P4K keys the shop by, a name-based UUID of its key
 * @param retired why the P4K retired the row, or {@code null}
 * @param visibleInBasetool whether the Basetool shows the shop: not retired
 * @param sources the game sources that know the row
 * @param key the shop's key, the CryGUID chain down to the shop entity
 * @param entityGuid the CryGUID of the shop entity, or {@code null}
 * @param entityName the name of the shop entity, or {@code null}
 * @param registryName the registry's shop name, or {@code null}
 * @param starSystem the star system whose registry holds the shop, or {@code null}
 * @param locationName the location container the starmap link goes by, or {@code null}
 * @param kind the shop kind, {@code UNKNOWN} for a kind the wire does not name, or {@code null}
 * @param brand the brand folder, or {@code null}
 * @param commodityExchange whether the shop is a commodity exchange or terminal
 * @param inventory the stem of the inventory file, or {@code null} while the item list is unknown
 * @param starmapObjectBt the Basetool id of the starmap object at the location, or {@code null}
 * @param starmapObjectGuid that object's P4K GUID, or {@code null}
 * @param items the items the shop's list names, or {@code null} while the list is unknown
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogShopDto(
    @NotNull UUID bt,
    @NotNull UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    boolean visibleInBasetool,
    @NotNull @Unmodifiable List<String> sources,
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
    @Nullable UUID starmapObjectBt,
    @Nullable UUID starmapObjectGuid,
    @Nullable @Unmodifiable List<ExchangeCatalogShopItemDto> items,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogShopDto {
    sources = List.copyOf(sources);
    items = items == null ? null : List.copyOf(items);
    corrections = List.copyOf(corrections);
  }
}
