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

import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialMatrixItemDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialPriceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.web.MoneyFormat;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.i18n.LocaleContextHolder;

/**
 * The terminal table and the price figures of the material detail page: each terminal's prices with
 * its location, planet tint and UEX update age, sorted by sale price, and the best sale, best
 * purchase and average sale across them. The table shows the last reported prices, the figures
 * compute with each terminal's expected price (REQ-DATA-030).
 */
public final class MaterialTerminalPrices {

  /** Placeholder shown for a price or container list that does not exist. */
  private static final String NO_VALUE = "–";

  /** Separator between the smallest and the largest container size. */
  private static final String RANGE_SEPARATOR = "–";

  /** Separator between the container sizes of the full list. */
  private static final String LIST_SEPARATOR = ", ";

  /** Separator between the parts of a location label. */
  private static final String LOCATION_SEPARATOR = " · ";

  /** Age beyond which a price counts as stale on UEX (REQ-UI-015). */
  static final Duration STALE_AFTER = Duration.ofDays(7);

  /** Orders rows by terminal name, case-insensitively. */
  private static final Comparator<Row> BY_TERMINAL_NAME =
      Comparator.comparing(Row::terminalName, String.CASE_INSENSITIVE_ORDER);

  /** Utility class — not instantiable. */
  private MaterialTerminalPrices() {}

  /**
   * UEX's running averages of one terminal's price row; each value is {@code null} when UEX carried
   * none or zero, which UEX uses for "no data".
   *
   * @param priceBuy the average purchase price per SCU
   * @param priceSell the average sale price per SCU
   * @param scuBuy the average SCU the terminal has for sale
   * @param scuSell the average SCU the terminal buys
   * @param scuSellStock the average SCU of the terminal's sell stock
   */
  public record Averages(
      @Nullable BigDecimal priceBuy,
      @Nullable BigDecimal priceSell,
      @Nullable Long scuBuy,
      @Nullable Long scuSell,
      @Nullable Long scuSellStock) {

    /**
     * The average sale price as the table shows it below the sale price.
     *
     * @return the formatted price, or {@code null} when UEX has no average
     */
    @Nullable
    public String sellText() {
      return priceSell == null ? null : format(priceSell);
    }

    /**
     * The average purchase price as the table shows it below the purchase price.
     *
     * @return the formatted price, or {@code null} when UEX has no average
     */
    @Nullable
    public String buyText() {
      return priceBuy == null ? null : format(priceBuy);
    }
  }

  /**
   * One terminal row of the detail table.
   *
   * @param terminalId the UEX terminal, or {@code null} when it is not in the price matrix
   * @param terminalName the terminal's name
   * @param location planet (or star system) and the city, station or outpost, or {@code null} when
   *     the terminal is not in the price matrix
   * @param planetCssClass the planet tint class from {@link PlanetColorResolver}
   * @param priceBuy the last reported purchase price per SCU, or {@code null} when the terminal
   *     sells none
   * @param priceSell the last reported sale price per SCU, or {@code null} when the terminal buys
   *     none
   * @param expectedBuy the purchase price per SCU the figures compute with, or {@code null}
   * @param expectedSell the sale price per SCU the figures compute with, or {@code null}
   * @param uexAge how long ago UEX last updated the terminal's price, or {@code null} when unknown
   * @param uexStale whether that update is older than {@link #STALE_AFTER}
   * @param averages UEX's running averages of the row
   * @param containerSizes the SCU container sizes the terminal handles for the material, in UEX
   *     order; empty when UEX lists none
   */
  public record Row(
      @Nullable UUID terminalId,
      @NotNull String terminalName,
      @Nullable String location,
      @NotNull String planetCssClass,
      @Nullable BigDecimal priceBuy,
      @Nullable BigDecimal priceSell,
      @Nullable BigDecimal expectedBuy,
      @Nullable BigDecimal expectedSell,
      @Nullable UexAge uexAge,
      boolean uexStale,
      @NotNull Averages averages,
      @NotNull @Unmodifiable List<Integer> containerSizes) {

    /**
     * The sale price as the table shows it.
     *
     * @return the formatted price, or a dash when the terminal buys none
     */
    @NotNull
    public String sellText() {
      return format(priceSell);
    }

    /**
     * The purchase price as the table shows it.
     *
     * @return the formatted price, or a dash when the terminal sells none
     */
    @NotNull
    public String buyText() {
      return format(priceBuy);
    }

    /**
     * The container sizes as the table cell shows them: the smallest and the largest size.
     *
     * @return {@code "1–32"}, a single size, or a dash when UEX lists none
     */
    @NotNull
    public String containerRangeText() {
      if (containerSizes.isEmpty()) {
        return NO_VALUE;
      }
      int min = containerSizes.stream().mapToInt(Integer::intValue).min().orElseThrow();
      int max = containerSizes.stream().mapToInt(Integer::intValue).max().orElseThrow();
      return min == max ? Integer.toString(min) : min + RANGE_SEPARATOR + max;
    }

    /**
     * Every container size, for the cell's tooltip.
     *
     * @return the sizes comma-separated, or {@code null} when UEX lists none
     */
    @Nullable
    public String containerListText() {
      return containerSizes.isEmpty()
          ? null
          : String.join(LIST_SEPARATOR, containerSizes.stream().map(String::valueOf).toList());
    }
  }

  /**
   * The price figures above the table, computed from the expected prices.
   *
   * @param bestSell the highest sale price, or {@code null} when no terminal buys the material
   * @param bestSellTerminal the terminal paying {@code bestSell}, or {@code null}
   * @param bestBuy the lowest purchase price, or {@code null} when no terminal sells the material
   * @param bestBuyTerminal the terminal asking {@code bestBuy}, or {@code null}
   * @param averageSell the mean sale price, or {@code null} when no terminal buys the material
   * @param sellTerminals the number of terminals that buy the material
   */
  public record Summary(
      @Nullable BigDecimal bestSell,
      @Nullable String bestSellTerminal,
      @Nullable BigDecimal bestBuy,
      @Nullable String bestBuyTerminal,
      @Nullable BigDecimal averageSell,
      int sellTerminals) {

    /**
     * The best sale price as the figure shows it.
     *
     * @return the formatted price, or a dash
     */
    @NotNull
    public String bestSellText() {
      return format(bestSell);
    }

    /**
     * The best purchase price as the figure shows it.
     *
     * @return the formatted price, or a dash
     */
    @NotNull
    public String bestBuyText() {
      return format(bestBuy);
    }

    /**
     * The average sale price as the figure shows it.
     *
     * @return the formatted price, or a dash
     */
    @NotNull
    public String averageSellText() {
      return format(averageSell);
    }
  }

  /**
   * Builds the table rows from the complete price list, taking each terminal's location from the
   * matrix rows of the same material; rows that buy the material come first, highest sale price
   * first, the rest by name.
   *
   * @param prices the material's complete price list
   * @param matrixItems the price-matrix rows of the material
   * @param now the instant the UEX ages are measured against
   * @return the sorted rows
   */
  @NotNull
  @Unmodifiable
  public static List<Row> rows(
      @NotNull List<MaterialPriceDto> prices,
      @NotNull List<MaterialMatrixItemDto> matrixItems,
      @NotNull Instant now) {
    Map<String, MaterialMatrixItemDto> byTerminal = new HashMap<>();
    for (MaterialMatrixItemDto item : matrixItems) {
      if (item.terminalName() != null) {
        byTerminal.putIfAbsent(item.terminalName(), item);
      }
    }
    List<Row> rows = new ArrayList<>(prices.size());
    for (MaterialPriceDto price : prices) {
      String name = price.terminalName() != null ? price.terminalName() : "";
      MaterialMatrixItemDto item = byTerminal.get(name);
      Instant updatedAt = price.uexUpdatedAt();
      rows.add(
          new Row(
              item == null ? null : item.terminalId(),
              name,
              item == null ? null : location(item),
              item == null
                  ? PlanetColorResolver.UNKNOWN_CLASS
                  : PlanetColorResolver.cssClassFor(item.starSystemName(), item.planetName()),
              positive(price.priceBuy()),
              positive(price.priceSell()),
              price.expectedPriceBuy(),
              price.expectedPriceSell(),
              UexAge.of(updatedAt, now),
              updatedAt != null && Duration.between(updatedAt, now).compareTo(STALE_AFTER) > 0,
              new Averages(
                  positive(price.priceBuyAvg()),
                  positive(price.priceSellAvg()),
                  positive(price.scuBuyAvg()),
                  positive(price.scuSellAvg()),
                  positive(price.scuSellStockAvg())),
              price.containerSizes() == null ? List.of() : List.copyOf(price.containerSizes())));
    }
    rows.sort(
        Comparator.comparing(
                Row::priceSell, Comparator.nullsLast(Comparator.<BigDecimal>reverseOrder()))
            .thenComparing(BY_TERMINAL_NAME));
    return List.copyOf(rows);
  }

  /**
   * The terminals that have a price for one side of the trade.
   *
   * @param rows the table rows
   * @param price the price of that side, e.g. {@code Row::priceSell}
   * @return their ids
   */
  @NotNull
  @Unmodifiable
  public static List<UUID> terminalsWith(
      @NotNull List<Row> rows, @NotNull Function<Row, @Nullable BigDecimal> price) {
    return rows.stream()
        .filter(row -> price.apply(row) != null)
        .map(Row::terminalId)
        .filter(Objects::nonNull)
        .toList();
  }

  /**
   * Picks the best sale, the best purchase and the average sale across the rows, the terminal first
   * by name on a tie.
   *
   * @param rows the table rows
   * @return the figures; all prices {@code null} when no row carries one
   */
  @NotNull
  public static Summary summarize(@NotNull List<Row> rows) {
    BigDecimal bestSell = null;
    String bestSellTerminal = null;
    BigDecimal bestBuy = null;
    String bestBuyTerminal = null;
    BigDecimal sellTotal = BigDecimal.ZERO;
    int sellCount = 0;
    for (Row row : rows.stream().sorted(BY_TERMINAL_NAME).toList()) {
      BigDecimal sell = row.expectedSell();
      if (sell != null) {
        sellTotal = sellTotal.add(sell);
        sellCount++;
        if (bestSell == null || sell.compareTo(bestSell) > 0) {
          bestSell = sell;
          bestSellTerminal = row.terminalName();
        }
      }
      BigDecimal buy = row.expectedBuy();
      if (buy != null && (bestBuy == null || buy.compareTo(bestBuy) < 0)) {
        bestBuy = buy;
        bestBuyTerminal = row.terminalName();
      }
    }
    return new Summary(
        bestSell,
        bestSellTerminal,
        bestBuy,
        bestBuyTerminal,
        sellCount == 0
            ? null
            : sellTotal.divide(BigDecimal.valueOf(sellCount), 2, RoundingMode.HALF_UP),
        sellCount);
  }

  /**
   * Keeps only the matrix rows of one material.
   *
   * @param matrixItems the whole price matrix
   * @param materialId the material
   * @return the material's matrix rows
   */
  @NotNull
  @Unmodifiable
  public static List<MaterialMatrixItemDto> forMaterial(
      @NotNull List<MaterialMatrixItemDto> matrixItems, @NotNull UUID materialId) {
    return matrixItems.stream().filter(item -> materialId.equals(item.materialId())).toList();
  }

  /**
   * The location label of a terminal: planet, or star system when it has none, then the city,
   * station or outpost.
   *
   * @param item the terminal's matrix row
   * @return the label, or {@code null} when the row names no place
   */
  @Nullable
  private static String location(@NotNull MaterialMatrixItemDto item) {
    String region = firstPresent(item.planetName(), item.starSystemName(), null);
    String place = firstPresent(item.cityName(), item.spaceStationName(), item.outpostName());
    if (region == null) {
      return place;
    }
    return place == null || place.equalsIgnoreCase(region)
        ? region
        : region + LOCATION_SEPARATOR + place;
  }

  /**
   * The first non-blank of up to three values.
   *
   * @param first the preferred value
   * @param second the first fallback
   * @param third the second fallback
   * @return the first non-blank value, or {@code null}
   */
  @Nullable
  private static String firstPresent(
      @Nullable String first, @Nullable String second, @Nullable String third) {
    for (String value : new String[] {first, second, third}) {
      if (value != null && !value.isBlank()) {
        return value;
      }
    }
    return null;
  }

  /**
   * Drops a price that is absent, zero or negative, which the backend uses for "not traded here".
   *
   * @param price the raw price
   * @return the price when positive, otherwise {@code null}
   */
  @Nullable
  @Contract("null -> null")
  private static BigDecimal positive(@Nullable BigDecimal price) {
    return price != null && price.signum() > 0 ? price : null;
  }

  /**
   * Drops an SCU figure that is absent or not positive, which UEX uses for "no data".
   *
   * @param scu the raw figure
   * @return the figure when positive, otherwise {@code null}
   */
  @Nullable
  @Contract("null -> null")
  private static Long positive(@Nullable Long scu) {
    return scu != null && scu > 0 ? scu : null;
  }

  /**
   * Formats a price with the separators of the request's language and at most two decimals, like
   * the price matrix.
   *
   * @param price the price, or {@code null}
   * @return the formatted price, or a dash for {@code null}
   */
  @NotNull
  private static String format(@Nullable BigDecimal price) {
    return price == null ? NO_VALUE : MoneyFormat.price(price, LocaleContextHolder.getLocale());
  }
}
