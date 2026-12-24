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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.withBackendStatus;

import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.client.StarmapPageBackendClient;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapPlaceDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapShopItemDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapShopsDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapStockDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapStockSectionDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapTradeDto;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The reads of the place details on the starmap page (REQ-MAP-015). */
@RestController
@RequestMapping(StarmapPageController.PAGE + "/places/{id}")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class StarmapPlaceDataController {

  /** Reads the places. */
  private final StarmapPageBackendClient starmapClient;

  /**
   * Reads a place's head and overview.
   *
   * @param id the starmap object
   * @return the place; {@code 404} for an object the starmap neither shows nor lists
   */
  @GetMapping
  @NotNull
  public ResponseEntity<StarmapPlaceDto> place(@PathVariable @NotNull UUID id) {
    return fresh(() -> starmapClient.place(id));
  }

  /**
   * Reads what a place trades.
   *
   * @param id the starmap object
   * @return its commodity terminals; {@code 404} for an object that is no place of the game
   */
  @GetMapping("/trade")
  @NotNull
  public ResponseEntity<StarmapTradeDto> trade(@PathVariable @NotNull UUID id) {
    return fresh(() -> starmapClient.trade(id));
  }

  /**
   * Reads the shops of a place.
   *
   * @param id the starmap object
   * @return its shops; {@code 404} for an object that is no place of the game
   */
  @GetMapping("/shops")
  @NotNull
  public ResponseEntity<StarmapShopsDto> shops(@PathVariable @NotNull UUID id) {
    return fresh(() -> starmapClient.shops(id));
  }

  /**
   * Reads what the caller finds at a place in stock.
   *
   * @param id the starmap object
   * @return the stock; {@code 404} for an object the starmap neither shows nor lists
   */
  @GetMapping("/stock")
  @NotNull
  public ResponseEntity<StarmapStockDto> stock(@PathVariable @NotNull UUID id) {
    return fresh(() -> starmapClient.stock(id));
  }

  /**
   * Reads one page of a stock section.
   *
   * @param id the starmap object
   * @param section the section
   * @param page the zero-based page
   * @return the section with that page's rows; {@code 404} when it has no entry for the caller
   */
  @GetMapping("/stock/{section}")
  @NotNull
  public ResponseEntity<StarmapStockSectionDto> stockSection(
      @PathVariable @NotNull UUID id,
      @PathVariable @NotNull String section,
      @RequestParam(defaultValue = "0") int page) {
    return fresh(() -> starmapClient.stockSection(id, section, page));
  }

  /**
   * Reads one page of a shop's items.
   *
   * @param id the starmap object
   * @param shopId the shop
   * @param query a part of an item's name; empty for every item
   * @param page the zero-based page
   * @return the items; {@code 404} when the place has no such shop with an item list
   */
  @GetMapping("/shops/{shopId}/items")
  @NotNull
  public ResponseEntity<PageResponse<StarmapShopItemDto>> shopItems(
      @PathVariable @NotNull UUID id,
      @PathVariable @NotNull UUID shopId,
      @RequestParam(defaultValue = "") @NotNull String query,
      @RequestParam(defaultValue = "0") int page) {
    return fresh(() -> starmapClient.shopItems(id, shopId, query, page));
  }

  /**
   * Hands out an answer of the backend that no cache keeps.
   *
   * @param read reads it
   * @return the answer
   * @throws ResponseStatusException {@code 502} when the backend sent none
   */
  @NotNull
  private static <T> ResponseEntity<T> fresh(@NotNull Supplier<T> read) {
    T answer = withBackendStatus(read);
    if (answer == null) {
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The backend sent no answer.");
    }
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(answer);
  }
}
