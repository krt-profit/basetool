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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopStock;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapShopRepository.CountRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapShopRepository.ItemRow;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the items of the starmap's shops from the stored UEX prices and P4K item lists. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredMapShops implements MapShopReader {

  private final MapShopRepository shopItems;

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, Integer> itemCounts(@NotNull List<MapShopStock> shops) {
    List<UUID> rowIds = new ArrayList<>();
    List<UUID> shopIds = new ArrayList<>();
    for (MapShopStock shop : shops) {
      for (UUID shopId : shop.shopIds()) {
        rowIds.add(shop.id());
        shopIds.add(shopId);
      }
    }
    List<UUID> terminalIds =
        shops.stream().filter(shop -> shop.terminalId() != null).map(MapShopStock::id).toList();
    return shopItems
        .countItems(
            UuidArrayLiteral.of(terminalIds),
            UuidArrayLiteral.of(rowIds),
            UuidArrayLiteral.of(shopIds))
        .stream()
        .collect(Collectors.toUnmodifiableMap(CountRow::getId, CountRow::getItems));
  }

  @NotNull
  @Override
  public Page<MapShopItem> items(
      @NotNull MapShopStock shop, @Nullable String search, @NotNull Pageable page) {
    return shopItems
        .findItems(
            shop.terminalId(),
            UuidArrayLiteral.of(shop.shopIds()),
            search == null ? null : LikePatterns.contains(search.toLowerCase(Locale.ROOT)),
            page)
        .map(StoredMapShops::itemOf);
  }

  @NotNull
  private static MapShopItem itemOf(@NotNull ItemRow row) {
    Long reportedAt = row.getReportedAt();
    return new MapShopItem(
        row.getId(),
        row.getName(),
        row.getNameDe(),
        price(row.getBuyPrice()),
        price(row.getSellPrice()),
        reportedAt == null ? null : Instant.ofEpochSecond(reportedAt));
  }

  /**
   * Reads UEX's zero as no price.
   *
   * @param value the price, or {@code null}
   * @return the price, or {@code null} unless it is above zero
   */
  @Nullable
  private static Double price(@Nullable Double value) {
    return value != null && value > 0 ? value : null;
  }
}
