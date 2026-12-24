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

import static de.greluc.krt.profit.basetool.frontend.starmap.web.FreshAnswers.fresh;

import de.greluc.krt.profit.basetool.frontend.starmap.client.StarmapPageBackendClient;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapOffersDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapStockPlacesDto;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The reads of the layers and filters on the starmap page (REQ-MAP-021, REQ-MAP-023). */
@RestController
@RequestMapping(StarmapPageController.PAGE + "/matches")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class StarmapMatchDataController {

  /** Reads the matches. */
  private final StarmapPageBackendClient starmapClient;

  /**
   * Reads where the caller has stock.
   *
   * @param block whose stock to read
   * @return the places by source; {@code 400} for an unknown block
   */
  @GetMapping("/stock")
  @NotNull
  public ResponseEntity<StarmapStockPlacesDto> stockPlaces(@RequestParam @NotNull String block) {
    return fresh(() -> starmapClient.stockPlaces(block));
  }

  /**
   * Reads the places that trade a commodity.
   *
   * @param id the commodity
   * @param side whether to buy or to sell it
   * @return one offer per place; {@code 404} for an unknown commodity, {@code 400} for an unknown
   *     side
   */
  @GetMapping("/commodity")
  @NotNull
  public ResponseEntity<StarmapOffersDto> commodityOffers(
      @RequestParam @NotNull UUID id, @RequestParam @NotNull String side) {
    return fresh(() -> starmapClient.commodityOffers(id, side));
  }

  /**
   * Reads the places with a shop that sells an item.
   *
   * @param id the item
   * @return one offer per place; {@code 404} for an unknown item
   */
  @GetMapping("/item")
  @NotNull
  public ResponseEntity<StarmapOffersDto> itemOffers(@RequestParam @NotNull UUID id) {
    return fresh(() -> starmapClient.itemOffers(id));
  }
}
