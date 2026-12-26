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

package de.greluc.krt.profit.basetool.frontend.starmap.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasurementRequest;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasurementResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasuringDrivesDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasuringShipsDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapOffersDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapPlaceDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapRedirectDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapShopItemDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapShopsDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapStockDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapStockPlacesDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapStockSectionDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapTradeDto;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/** Typed backend client of the starmap (REQ-MAP-013), over {@link BackendApiClient}. */
@Service
@RequiredArgsConstructor
public class StarmapPageBackendClient {

  private static final String MEASUREMENTS = "/api/v1/starmap/measurements";

  /** The ships a member can measure with. */
  private static final String MEASURING_SHIPS = MEASUREMENTS + "/ships";

  /** The quantum drives that can be chosen for a ship type. */
  private static final String MEASURING_DRIVES = MEASUREMENTS + "/drives?shipTypeId={shipTypeId}";

  private static final String REDIRECT = "/api/v1/starmap/redirects?id={id}";
  private static final String PLACES = "/api/v1/starmap/places";
  private static final String PLACE = PLACES + "?id={id}";
  private static final String TRADE = PLACES + "/trade?id={id}";
  private static final String SHOPS = PLACES + "/shops?id={id}";
  private static final String SHOP_ITEMS =
      PLACES + "/shops/items?id={id}&shopId={shopId}&query={query}&page={page}&size={size}";
  private static final String STOCK = PLACES + "/stock?id={id}";
  private static final String STOCK_SECTION = PLACES + "/stock/{section}?id={id}&page={page}";
  private static final String STOCK_PLACES = "/api/v1/starmap/matches/stock?block={block}";
  private static final String COMMODITY_OFFERS =
      "/api/v1/starmap/matches/commodity?id={id}&side={side}";
  private static final String ITEM_OFFERS = "/api/v1/starmap/matches/item?id={id}";

  /** How many items of a shop one page holds. */
  private static final int ITEMS_PER_PAGE = 50;

  private static final ParameterizedTypeReference<PageResponse<StarmapShopItemDto>> ITEM_PAGE =
      new ParameterizedTypeReference<>() {};

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads every star system with its map objects from the frontend's own catalogue.
   *
   * @return the starmap, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapResponse starmap() {
    return backendApiClient.getCached(CachedCatalog.STARMAP, StarmapResponse.class);
  }

  /**
   * Finds the object a former id leads to.
   *
   * @param id an id no object of the starmap has
   * @return the object, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapRedirectDto redirect(@NotNull UUID id) {
    return backendApiClient.get(REDIRECT, StarmapRedirectDto.class, id);
  }

  /**
   * Reads the head and the overview of a place.
   *
   * @param id the starmap object
   * @return the place, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapPlaceDto place(@NotNull UUID id) {
    return backendApiClient.get(PLACE, StarmapPlaceDto.class, id);
  }

  /**
   * Reads what a place trades.
   *
   * @param id the starmap object
   * @return its commodity terminals, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapTradeDto trade(@NotNull UUID id) {
    return backendApiClient.get(TRADE, StarmapTradeDto.class, id);
  }

  /**
   * Reads the shops of a place.
   *
   * @param id the starmap object
   * @return its shops, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapShopsDto shops(@NotNull UUID id) {
    return backendApiClient.get(SHOPS, StarmapShopsDto.class, id);
  }

  /**
   * Reads what the caller finds at a place in stock.
   *
   * @param id the starmap object
   * @return the stock, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapStockDto stock(@NotNull UUID id) {
    return backendApiClient.get(STOCK, StarmapStockDto.class, id);
  }

  /**
   * Reads one page of a stock section.
   *
   * @param id the starmap object
   * @param section the section
   * @param page the zero-based page
   * @return the section with that page's rows, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapStockSectionDto stockSection(@NotNull UUID id, @NotNull String section, int page) {
    return backendApiClient.get(STOCK_SECTION, StarmapStockSectionDto.class, section, id, page);
  }

  /**
   * Measures the way over a chain of points. It stores nothing.
   *
   * @param request the points and conditions
   * @return the sections and the total, or {@code null} when the backend sent no body
   */
  @Nullable
  public MeasurementResponse measure(@NotNull MeasurementRequest request) {
    return backendApiClient.post(MEASUREMENTS, request, MeasurementResponse.class);
  }

  /**
   * Reads the ships the caller can measure with.
   *
   * @return their own ships and the offered types, or {@code null} when the backend sent no body
   */
  @Nullable
  public MeasuringShipsDto measuringShips() {
    return backendApiClient.get(MEASURING_SHIPS, MeasuringShipsDto.class);
  }

  /**
   * Reads the quantum drives that can be chosen for a ship type.
   *
   * @param shipTypeId the ship type
   * @return the drives, or {@code null} when the backend sent no body
   */
  @Nullable
  public MeasuringDrivesDto measuringDrives(@NotNull UUID shipTypeId) {
    return backendApiClient.get(MEASURING_DRIVES, MeasuringDrivesDto.class, shipTypeId);
  }

  /**
   * Reads where the caller has stock.
   *
   * @param block whose stock to read, the backend's {@code MapStockBlock}
   * @return the places by source, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapStockPlacesDto stockPlaces(@NotNull String block) {
    return backendApiClient.get(STOCK_PLACES, StarmapStockPlacesDto.class, block);
  }

  /**
   * Reads the places that trade a commodity.
   *
   * @param id the commodity
   * @param side whether to buy or to sell it, the backend's {@code MapTradeSide}
   * @return one offer per place, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapOffersDto commodityOffers(@NotNull UUID id, @NotNull String side) {
    return backendApiClient.get(COMMODITY_OFFERS, StarmapOffersDto.class, id, side);
  }

  /**
   * Reads the places with a shop that sells an item.
   *
   * @param id the item
   * @return one offer per place, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapOffersDto itemOffers(@NotNull UUID id) {
    return backendApiClient.get(ITEM_OFFERS, StarmapOffersDto.class, id);
  }

  /**
   * Reads one page of a shop's items.
   *
   * @param id the starmap object
   * @param shopId the shop
   * @param query a part of an item's name; empty for every item
   * @param page the zero-based page
   * @return the items, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<StarmapShopItemDto> shopItems(
      @NotNull UUID id, @NotNull UUID shopId, @NotNull String query, int page) {
    return backendApiClient.get(SHOP_ITEMS, ITEM_PAGE, id, shopId, query, page, ITEMS_PER_PAGE);
  }
}
