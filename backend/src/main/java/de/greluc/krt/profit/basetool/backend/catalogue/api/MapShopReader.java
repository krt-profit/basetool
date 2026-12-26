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

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Reads the items of the shops on the starmap: what UEX prices at the terminal and what the game's
 * known item lists add (REQ-MAP-018).
 */
public interface MapShopReader {

  /**
   * Counts the items of some shops, each item once per shop.
   *
   * @param shops the shops
   * @return the counts by {@link MapShopStock#id()}, without the shops that list none
   */
  @NotNull
  @Unmodifiable
  Map<UUID, Integer> itemCounts(@NotNull List<MapShopStock> shops);

  /**
   * Pages the items of a shop, those with a price first and then by name.
   *
   * @param shop the shop
   * @param search a part of the English or German name, or {@code null} for every item
   * @param page the page, without a sort
   * @return the items
   */
  @NotNull
  Page<MapShopItem> items(
      @NotNull MapShopStock shop, @Nullable String search, @NotNull Pageable page);
}
