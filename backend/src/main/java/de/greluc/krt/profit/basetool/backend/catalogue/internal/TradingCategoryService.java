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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradingCategoryDto;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The commodity categories the trading lists filter by (REQ-TRADE-047). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TradingCategoryService {

  private final MaterialCategoryRepository categoryRepository;
  private final MaterialPriceRepository priceRepository;

  /**
   * The categories with a commodity that a visible terminal trades, in the category itself or in a
   * subgroup.
   *
   * @return the options, each followed by its subgroups
   */
  public @NotNull List<TradingCategoryDto> findOptions() {
    return MaterialCategoryTree.of(categoryRepository.findNodes())
        .options(priceRepository.findTradedCategoryIds());
  }

  /**
   * The categories a chosen category stands for: itself and every subgroup.
   *
   * @param categoryId the chosen category
   * @return the ids
   */
  public @NotNull Set<UUID> withSubgroups(@NotNull UUID categoryId) {
    return MaterialCategoryTree.of(categoryRepository.findNodes()).withSubgroups(categoryId);
  }
}
