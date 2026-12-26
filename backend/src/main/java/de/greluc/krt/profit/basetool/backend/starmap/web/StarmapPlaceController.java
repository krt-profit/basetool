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

package de.greluc.krt.profit.basetool.backend.starmap.web;

import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.platform.api.PaginationUtil;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSection;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapPlaceDto;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapPlaceService;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapShopItemDto;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapShopService;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapShopsDto;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapStockDto;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapStockSectionDto;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapStockService;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapTradeDto;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapTradeService;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The details of the places on the starmap, open to every signed-in member (REQ-MAP-015). A place
 * and a shop are named in the query string only, which no log line carries (REQ-MAP-035).
 */
@RestController
@RequestMapping("/api/v1/starmap/places")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class StarmapPlaceController {

  private final StarmapPlaceService places;
  private final StarmapTradeService trade;
  private final StarmapShopService shops;
  private final StarmapStockService stock;

  /**
   * Returns a place's head and overview.
   *
   * @param id the starmap object
   * @return the place; {@code 404} for an object the starmap neither shows nor lists
   */
  @GetMapping
  public StarmapPlaceDto getPlace(@RequestParam UUID id) {
    return found(places.read(id));
  }

  /**
   * Returns the commodity terminals of a place with their prices.
   *
   * @param id the starmap object
   * @return the terminals; {@code 404} for an object the starmap neither shows nor lists, or one
   *     that is no longer in the game
   */
  @GetMapping("/trade")
  public StarmapTradeDto getTrade(@RequestParam UUID id) {
    return found(trade.read(id));
  }

  /**
   * Returns the shops of a place.
   *
   * @param id the starmap object
   * @return the shops; {@code 404} for an object the starmap neither shows nor lists, or one that
   *     is no longer in the game
   */
  @GetMapping("/shops")
  public StarmapShopsDto getShops(@RequestParam UUID id) {
    return found(shops.read(id));
  }

  /**
   * Returns one page of a shop's items, those with a price first and then by name.
   *
   * @param id the starmap object
   * @param shopId the shop
   * @param query a part of an item's name; blank for every item
   * @param page zero-based page index
   * @param size page size
   * @return the items; {@code 404} when the place has no such shop with an item list
   */
  @GetMapping("/shops/items")
  public PageResponse<StarmapShopItemDto> getShopItems(
      @RequestParam UUID id,
      @RequestParam UUID shopId,
      @RequestParam(required = false) @Nullable String query,
      @RequestParam(required = false) @Nullable Integer page,
      @RequestParam(required = false) @Nullable Integer size) {
    return PageResponse.of(
        found(
            shops.items(
                id,
                shopId,
                StringNormalization.trimToNull(query),
                PaginationUtil.createUnsortedPageRequest(page, size))));
  }

  /**
   * Returns what the caller finds at a place in stock, each section with its first rows.
   *
   * @param id the starmap object
   * @return the stock, without sections when there is none for the caller; {@code 404} for an
   *     object the starmap neither shows nor lists
   */
  @GetMapping("/stock")
  public StarmapStockDto getStock(@RequestParam UUID id) {
    return found(stock.read(id));
  }

  /**
   * Returns one page of a stock section.
   *
   * @param id the starmap object
   * @param section the section
   * @param page zero-based page index
   * @return the section with that page's rows; {@code 404} when it has no entry for the caller
   */
  @GetMapping("/stock/{section}")
  public StarmapStockSectionDto getStockSection(
      @RequestParam UUID id,
      @PathVariable MapStockSection section,
      @RequestParam(defaultValue = "0") int page) {
    return found(stock.page(id, section, Math.max(0, page)));
  }

  /**
   * Hands out what was read about a place.
   *
   * @param answer the answer, empty for an object without a place on the starmap
   * @return the answer
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when it is empty
   */
  @NotNull
  private static <T> T found(@NotNull Optional<T> answer) {
    return Entities.require(answer, "Place not found on the starmap");
  }
}
