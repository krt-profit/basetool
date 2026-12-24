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

import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockBlock;
import de.greluc.krt.profit.basetool.backend.starmap.internal.FilterBudgetConfig;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapStockPlacesDto;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapStockService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The places that match a layer or a filter of the starmap, open to every signed-in member under
 * one budget (REQ-MAP-023, REQ-MAP-035).
 */
@RestController
@RequestMapping(FilterBudgetConfig.MATCHES_PATH)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class StarmapMatchController {

  private final StarmapStockService stock;

  /**
   * Returns where the caller has stock.
   *
   * @param block whose stock to read
   * @return the places of each source with their number of entries
   */
  @GetMapping("/stock")
  public StarmapStockPlacesDto getStockPlaces(@RequestParam MapStockBlock block) {
    return stock.places(block);
  }
}
