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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopStock;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

/** Reads the shops of the starmap's places and their items (REQ-MAP-018). */
@Service
@RequiredArgsConstructor
public class StarmapShopService {

  private final StarmapPlaces places;
  private final MapShopReader shops;
  private final StarmapProperties properties;
  private final Clock clock;

  /**
   * Reads the shops of a place.
   *
   * @param id the starmap object
   * @return its shops, or empty for an object that is not a place of the game on the starmap
   */
  @NotNull
  public Optional<StarmapShopsDto> read(@NotNull UUID id) {
    return places.inGame(id).map(this::shopsOf);
  }

  /**
   * Pages the items of a shop.
   *
   * @param id the starmap object
   * @param shopId the shop, as {@link #read} names it
   * @param search a part of an item's name, or {@code null} for every item
   * @param page the page, without a sort
   * @return the items, or empty when the place has no such shop with an item list
   */
  @NotNull
  public Optional<Page<StarmapShopItemDto>> items(
      @NotNull UUID id, @NotNull UUID shopId, @Nullable String search, @NotNull Pageable page) {
    Instant oldBefore = clock.instant().minus(properties.shops().oldAfter());
    return places
        .inGame(id)
        .flatMap(place ->
            StarmapShop.at(place).stream().filter(shop -> shop.id().equals(shopId)).findFirst())
        .map(StarmapShop::stock)
        .map(stock ->
            shops.items(stock, search, page).map(item -> StarmapShopItemDto.of(item, oldBefore)));
  }

  @NotNull
  private StarmapShopsDto shopsOf(@NotNull MapObjectFacts place) {
    List<StarmapShop> rows = StarmapShop.at(place);
    List<MapShopStock> listed =
        rows.stream().map(StarmapShop::stock).filter(Objects::nonNull).toList();
    Map<UUID, Integer> counts = shops.itemCounts(listed);
    return new StarmapShopsDto(
        folded(
            rows.stream()
                .map(row ->
                    new StarmapShopDto(
                        row.id(),
                        row.name(),
                        row.kind(),
                        row.terminalKind(),
                        row.stock() == null ? null : counts.getOrDefault(row.id(), 0),
                        1))
                .toList()));
  }

  /**
   * Folds the shops without items that share name and kind into the first of them.
   *
   * @param shops the shops of a place
   * @return the rows, in the order of the shops
   */
  @NotNull
  @Unmodifiable
  private static List<StarmapShopDto> folded(@NotNull List<StarmapShopDto> shops) {
    Map<List<Object>, StarmapShopDto> rows = new LinkedHashMap<>();
    for (StarmapShopDto shop : shops) {
      List<Object> key =
          shop.listsItems()
              ? List.of(shop.id())
              : Arrays.asList(shop.name(), shop.kind(), shop.terminalKind());
      rows.merge(key, shop, (first, _) -> first.withOneMore());
    }
    return List.copyOf(rows.values());
  }
}
