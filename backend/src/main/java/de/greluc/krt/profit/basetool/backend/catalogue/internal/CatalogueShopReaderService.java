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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShopReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the facts of every shop for the member variant of the exchange catalogue snapshots
 * (REQ-CATX-027); the UEX terminal link stays behind.
 */
@Service
@RequiredArgsConstructor
class CatalogueShopReaderService implements CatalogueShopReader {

  /** Orders items by their GUID text, an item without GUID last, then by item id text. */
  private static final Comparator<CatalogueShopFacts.Item> ITEM_ORDER =
      Comparator.comparing(
              CatalogueShopFacts.Item::itemP4kUuid,
              Comparator.nullsLast(Comparator.comparing(UUID::toString)))
          .thenComparing(item -> item.itemId().toString());

  private final CatalogueShopFactsRepository shops;

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<CatalogueShopFacts> allShops() {
    List<Shop> rows = shops.findAllShops();
    Map<UUID, UUID> objectGuids = new HashMap<>();
    shops.findShopStarmapGuids().forEach(guid -> objectGuids.put(guid.id(), guid.p4kUuid()));
    Map<UUID, List<CatalogueShopFacts.Item>> items = itemsByShop();
    return rows.stream().map(row -> facts(row, objectGuids, items)).toList();
  }

  /**
   * Builds one shop's facts.
   *
   * @param row the shop
   * @param objectGuids the P4K GUIDs of the linked starmap objects by Basetool id
   * @param items the item lists by shop id, each ordered
   * @return the facts
   */
  @NotNull
  private static CatalogueShopFacts facts(
      @NotNull Shop row,
      @NotNull Map<UUID, UUID> objectGuids,
      @NotNull Map<UUID, List<CatalogueShopFacts.Item>> items) {
    UUID object = row.getStarmapObjectId();
    P4kShopKind kind = row.getKind();
    return new CatalogueShopFacts(
        row.getId(),
        row.getP4kUuid(),
        row.getShopKey(),
        row.getEntityGuid(),
        row.getEntityName(),
        row.getRegistryName(),
        row.getStarSystem(),
        row.getLocationName(),
        kind == null ? null : kind.name(),
        row.getBrand(),
        row.isCommodityExchange(),
        row.getInventory(),
        object,
        object == null ? null : objectGuids.get(object),
        itemsOf(row, items),
        row.getP4kDeletedAt(),
        row.getP4kHiddenAt());
  }

  /**
   * Reads a shop's item list.
   *
   * @param row the shop
   * @param items the item lists by shop id
   * @return the list, empty when the known list names nothing, {@code null} while it is unknown
   */
  @Nullable
  private static List<CatalogueShopFacts.Item> itemsOf(
      @NotNull Shop row, @NotNull Map<UUID, List<CatalogueShopFacts.Item>> items) {
    return row.hasItemList() ? items.getOrDefault(row.getId(), List.of()) : null;
  }

  /**
   * Reads every item link, grouped by shop.
   *
   * @return the items ordered by item GUID, by shop id
   */
  @NotNull
  private Map<UUID, List<CatalogueShopFacts.Item>> itemsByShop() {
    Map<UUID, List<CatalogueShopFacts.Item>> byShop = new HashMap<>();
    for (StoredShopItem item : shops.findAllItems()) {
      byShop
          .computeIfAbsent(item.shopId(), _ -> new ArrayList<>())
          .add(new CatalogueShopFacts.Item(item.gameItemId(), item.itemP4kUuid()));
    }
    byShop.replaceAll((_, listed) -> listed.stream().sorted(ITEM_ORDER).toList());
    return byShop;
  }
}
