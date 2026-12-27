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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ExpectedPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPriceOverviewDto;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import de.greluc.krt.profit.basetool.backend.kernel.ListPages;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Summarises each traded material by its lowest purchase and highest sale price, every terminal
 * entering with its {@link ExpectedPrice} (REQ-UI-039). One query reads all rows; the summaries are
 * ordered and paged in memory.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MaterialPriceOverviewService {

  private final MaterialPriceRepository materialPriceRepository;

  /**
   * Returns one page of the materials a visible terminal trades at a positive price.
   *
   * @param name a part of the material name, matched literally and case-insensitively, or {@code
   *     null} for all
   * @param pageable the page, sorted by {@code name}, {@code id}, {@code minPriceBuy} or {@code
   *     maxPriceSell}; materials without the sorted price come last
   * @return the page of summaries
   * @throws IllegalArgumentException when the sort names another property
   */
  @NotNull
  public Page<MaterialPriceOverviewDto> getMaterialPriceOverview(
      @Nullable String name, @NotNull Pageable pageable) {
    Collection<List<MaterialTradeRow>> rowsByMaterial =
        materialPriceRepository.findTradeRows(LikePatterns.escapeNullable(name)).stream()
            .collect(Collectors.groupingBy(MaterialTradeRow::materialId))
            .values();
    List<MaterialPriceOverviewDto> overview =
        rowsByMaterial.stream()
            .map(MaterialPriceOverviewService::summary)
            .sorted(order(pageable.getSort()))
            .toList();
    return ListPages.page(overview, pageable);
  }

  /**
   * Condenses one material's rows.
   *
   * @param rows the material's trading terminals; never empty
   * @return the material with its best expected prices
   */
  @NotNull
  private static MaterialPriceOverviewDto summary(@NotNull List<MaterialTradeRow> rows) {
    MaterialTradeRow material = rows.getFirst();
    return new MaterialPriceOverviewDto(
        material.materialId(),
        material.name(),
        material.categoryId(),
        material.categoryName(),
        material.categoryVersion(),
        material.isIllegal(),
        material.isVolatileQt(),
        material.isVolatileTime(),
        best(
            rows,
            row -> ExpectedPrice.of(row.priceBuy(), row.priceBuyAvg()),
            Comparator.naturalOrder()),
        best(
            rows,
            row -> ExpectedPrice.of(row.priceSell(), row.priceSellAvg()),
            Comparator.reverseOrder()),
        material.nameDe());
  }

  /**
   * The best price of one side across the terminals.
   *
   * @param rows the material's trading terminals
   * @param expected reads the side's expected price, {@code null} when it is not traded there
   * @param order puts the better price first
   * @return the best price, or {@code null} when no terminal trades the side
   */
  @Nullable
  private static BigDecimal best(
      @NotNull List<MaterialTradeRow> rows,
      @NotNull Function<MaterialTradeRow, @Nullable BigDecimal> expected,
      @NotNull Comparator<BigDecimal> order) {
    return rows.stream().map(expected).filter(Objects::nonNull).min(order).orElse(null);
  }

  /**
   * Turns a sort into an order of the summaries, ties going by id.
   *
   * @param sort the sort
   * @return the order
   */
  @NotNull
  private static Comparator<MaterialPriceOverviewDto> order(@NotNull Sort sort) {
    return sort.stream()
        .map(MaterialPriceOverviewService::order)
        .reduce(Comparator::thenComparing)
        .map(order -> order.thenComparing(MaterialPriceOverviewDto::id))
        .orElseGet(() -> Comparator.comparing(MaterialPriceOverviewDto::id));
  }

  /**
   * Turns one sort term into an order of the summaries.
   *
   * @param term the property and its direction
   * @return the order
   */
  @NotNull
  private static Comparator<MaterialPriceOverviewDto> order(@NotNull Sort.Order term) {
    return switch (term.getProperty()) {
      case "name" -> by(MaterialPriceOverviewDto::name, String.CASE_INSENSITIVE_ORDER, term);
      case "id" -> by(MaterialPriceOverviewDto::id, Comparator.naturalOrder(), term);
      case "minPriceBuy" ->
          by(MaterialPriceOverviewDto::minPriceBuy, Comparator.naturalOrder(), term);
      case "maxPriceSell" ->
          by(MaterialPriceOverviewDto::maxPriceSell, Comparator.naturalOrder(), term);
      default -> throw new IllegalArgumentException("Unsupported sort: " + term.getProperty());
    };
  }

  /**
   * Orders the summaries by one value in a sort term's direction, missing values last.
   *
   * @param value reads the value, {@code null} when it is missing
   * @param ascending the ascending order of the values
   * @param term the sort term
   * @param <T> the type of the value
   * @return the order
   */
  @NotNull
  private static <T> Comparator<MaterialPriceOverviewDto> by(
      @NotNull Function<MaterialPriceOverviewDto, @Nullable T> value,
      @NotNull Comparator<T> ascending,
      @NotNull Sort.Order term) {
    return Comparator.comparing(
        value, Comparator.nullsLast(term.isAscending() ? ascending : ascending.reversed()));
  }
}
