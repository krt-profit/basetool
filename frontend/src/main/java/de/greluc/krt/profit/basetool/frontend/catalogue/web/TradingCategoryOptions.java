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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.TradingCategoryDto;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.ui.Model;

/** The options of the category filter both trading lists show (REQ-TRADE-047). */
@Slf4j
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class TradingCategoryOptions {

  /** The model attribute {@code catalogue/fragments/category-options} reads. */
  private static final String ATTRIBUTE = "tradingCategories";

  /**
   * Adds the options to a page's model; a failed read leaves only the "all categories" choice.
   *
   * @param model the page's model
   * @param client reads the categories
   */
  static void addTo(@NotNull Model model, @NotNull CatalogueBackendClient client) {
    List<TradingCategoryDto> options =
        SectionFallback.load(log, "trading-categories", client::tradingCategories, List.of());
    model.addAttribute(ATTRIBUTE, options == null ? List.of() : options);
  }
}
