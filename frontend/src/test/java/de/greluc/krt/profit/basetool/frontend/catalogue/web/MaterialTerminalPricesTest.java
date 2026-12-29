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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialMatrixItemDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialPriceDto;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

/**
 * Unit tests of {@link MaterialTerminalPrices}: row order, locations and planet tints, and the
 * price figures of the material detail page.
 */
class MaterialTerminalPricesTest {

  /** The material every case is about. */
  private static final UUID MATERIAL = UUID.fromString("00000000-0000-0000-0000-000000000001");

  /** The instant every UEX age is measured against. */
  private static final Instant NOW = Instant.parse("2026-10-17T12:00:00Z");

  /** Renders the prices as a German page does, whatever the machine's default locale. */
  @BeforeEach
  void germanPage() {
    LocaleContextHolder.setLocale(Locale.GERMAN);
  }

  /** Leaves no locale behind for the next test. */
  @AfterEach
  void resetLocale() {
    LocaleContextHolder.resetLocaleContext();
  }

  /**
   * Each row carries the age of its own UEX update; only an update older than seven days is stale,
   * and a row without one has neither.
   */
  @Test
  void rows_carryTheUexAgeAndMarkUpdatesOlderThanSevenDaysAsStale() {
    List<MaterialTerminalPrices.Row> rows =
        MaterialTerminalPrices.rows(
            List.of(
                price("Fresh", null, "90", NOW.minus(Duration.ofHours(3))),
                price("Edge", null, "80", NOW.minus(Duration.ofDays(7))),
                price("Old", null, "70", NOW.minus(Duration.ofDays(19))),
                price("Unknown", null, "60")),
            List.of(),
            NOW);

    assertThat(rows)
        .extracting(
            MaterialTerminalPrices.Row::terminalName,
            row -> row.uexAge() == null ? null : row.uexAge().unit(),
            row -> row.uexAge() == null ? null : row.uexAge().amount(),
            MaterialTerminalPrices.Row::uexStale)
        .containsExactly(
            tuple("Fresh", "hours", 3L, false),
            tuple("Edge", "days", 7L, false),
            tuple("Old", "days", 19L, true),
            tuple("Unknown", null, null, false));
    assertThat(rows.get(2).uexAge().syncedAt()).isEqualTo(NOW.minus(Duration.ofDays(19)));
  }

  /**
   * Rows that buy the material come first, highest sale first; the rest follow by name, and a zero
   * price counts as not traded.
   */
  @Test
  void rows_sortBySalePriceAndDropNonPositivePrices() {
    List<MaterialTerminalPrices.Row> rows =
        MaterialTerminalPrices.rows(
            List.of(
                price("Zeta", "10", null),
                price("Lorville CBD", null, "88.2"),
                price("Area18 TDD", "80", "89.6"),
                price("Alpha", "0", "0")),
            List.of(),
            NOW);

    assertThat(rows)
        .extracting(MaterialTerminalPrices.Row::terminalName)
        .containsExactly("Area18 TDD", "Lorville CBD", "Alpha", "Zeta");
    assertThat(rows.get(2).priceBuy()).isNull();
    assertThat(rows.get(2).sellText()).isEqualTo("–");
    assertThat(rows.get(0).sellText()).isEqualTo("89,6");
  }

  /** A terminal in the matrix gets its location and planet tint; one outside it gets neither. */
  @Test
  void rows_takeLocationAndTintFromTheMatrix() {
    List<MaterialTerminalPrices.Row> rows =
        MaterialTerminalPrices.rows(
            List.of(price("Area18 TDD", null, "89.6"), price("Unknown", null, "50")),
            List.of(
                matrix("Area18 TDD", "Stanton", "ArcCorp", "Area18", null),
                matrix("Everus Harbor", "Stanton", "Hurston", null, "Everus Harbor")),
            NOW);

    assertThat(rows.get(0).location()).isEqualTo("ArcCorp · Area18");
    assertThat(rows.get(0).planetCssClass()).isEqualTo("planet-arccorp");
    assertThat(rows.get(1).location()).isNull();
    assertThat(rows.get(1).planetCssClass()).isEqualTo(PlanetColorResolver.UNKNOWN_CLASS);
  }

  /** The figures pick the best sale, the best purchase and the mean sale with its count. */
  @Test
  void summarize_picksBestPricesAndAverage() {
    MaterialTerminalPrices.Summary summary =
        MaterialTerminalPrices.summarize(
            MaterialTerminalPrices.rows(
                List.of(
                    price("Area18 TDD", "80", "89.6"),
                    price("Lorville CBD", "75.5", "88.2"),
                    price("Everus Harbor", null, "86.9")),
                List.of(),
                NOW));

    assertThat(summary.bestSell()).isEqualByComparingTo("89.6");
    assertThat(summary.bestSellTerminal()).isEqualTo("Area18 TDD");
    assertThat(summary.bestBuy()).isEqualByComparingTo("75.5");
    assertThat(summary.bestBuyTerminal()).isEqualTo("Lorville CBD");
    assertThat(summary.averageSell()).isEqualByComparingTo("88.23");
    assertThat(summary.sellTerminals()).isEqualTo(3);
    assertThat(summary.averageSellText()).isEqualTo("88,23");
  }

  /**
   * The figures compute with the expected prices while the rows keep the last reported price and
   * its order (REQ-DATA-030).
   */
  @Test
  void summarize_usesTheExpectedPrices_whileTheRowsShowTheLastReportedOnes() {
    List<MaterialTerminalPrices.Row> rows =
        MaterialTerminalPrices.rows(
            List.of(
                expected("Area18 TDD", "500", "600", "520", "540"),
                expected("Lorville CBD", "510", "560", "505", "555"),
                expected("Everus Harbor", null, "400", null, "400")),
            List.of(),
            NOW);

    MaterialTerminalPrices.Summary summary = MaterialTerminalPrices.summarize(rows);

    assertThat(rows)
        .extracting(MaterialTerminalPrices.Row::terminalName, MaterialTerminalPrices.Row::sellText)
        .containsExactly(
            tuple("Area18 TDD", "600"),
            tuple("Lorville CBD", "560"),
            tuple("Everus Harbor", "400"));
    assertThat(summary.bestSell()).isEqualByComparingTo("555");
    assertThat(summary.bestSellTerminal()).isEqualTo("Lorville CBD");
    assertThat(summary.bestBuy()).isEqualByComparingTo("505");
    assertThat(summary.bestBuyTerminal()).isEqualTo("Lorville CBD");
    assertThat(summary.averageSell()).isEqualByComparingTo("498.33");
    assertThat(summary.sellTerminals()).isEqualTo(3);
  }

  /** Equal expected prices name the terminal first by name, not the one first in the table. */
  @Test
  void summarize_tiedExpectedPrices_nameTheTerminalFirstByName() {
    MaterialTerminalPrices.Summary summary =
        MaterialTerminalPrices.summarize(
            MaterialTerminalPrices.rows(
                List.of(
                    expected("Zulu", "480", "600", "500", "540"),
                    expected("Alpha", "490", "510", "500", "540")),
                List.of(),
                NOW));

    assertThat(summary.bestSellTerminal()).isEqualTo("Alpha");
    assertThat(summary.bestBuyTerminal()).isEqualTo("Alpha");
  }

  /** An English page shows the same prices with a decimal point (REQ-UI-038). */
  @Test
  void prices_followTheLanguageOfThePage() {
    LocaleContextHolder.setLocale(Locale.ENGLISH);
    MaterialTerminalPrices.Summary summary =
        MaterialTerminalPrices.summarize(
            MaterialTerminalPrices.rows(
                List.of(price("Area18 TDD", "80", "1289.6"), price("Lorville CBD", "75.5", "88.2")),
                List.of(),
                NOW));

    assertThat(summary.bestSellText()).isEqualTo("1,289.6");
    assertThat(summary.averageSellText()).isEqualTo("688.9");
  }

  /** Without any price every figure is empty and shown as a dash. */
  @Test
  void summarize_withoutPrices_isEmpty() {
    MaterialTerminalPrices.Summary summary = MaterialTerminalPrices.summarize(List.of());

    assertThat(summary.bestSell()).isNull();
    assertThat(summary.bestBuy()).isNull();
    assertThat(summary.averageSell()).isNull();
    assertThat(summary.sellTerminals()).isZero();
    assertThat(summary.bestSellText()).isEqualTo("–");
    assertThat(summary.bestBuyText()).isEqualTo("–");
  }

  /** Only the matrix rows of the requested material are kept. */
  @Test
  void forMaterial_keepsOnlyTheMaterialsRows() {
    MaterialMatrixItemDto other =
        new MaterialMatrixItemDto(
            UUID.randomUUID(),
            "Gold",
            false,
            false,
            false,
            null,
            UUID.randomUUID(),
            "X",
            "X",
            "Stanton",
            null,
            null,
            null,
            null,
            null,
            null,
            false,
            false,
            false);

    assertThat(
            MaterialTerminalPrices.forMaterial(
                List.of(matrix("Area18 TDD", "Stanton", "ArcCorp", "Area18", null), other),
                MATERIAL))
        .extracting(MaterialMatrixItemDto::terminalName)
        .containsExactly("Area18 TDD");
  }

  /**
   * A row carries UEX's positive averages formatted like its prices, drops zero averages as "no
   * data", and shows its container sizes as a range with the full list beside it.
   */
  @Test
  void rows_carryTheUexAveragesAndContainerSizes() {
    MaterialPriceDto averaged =
        new MaterialPriceDto(
            UUID.randomUUID(),
            "Area18 TDD",
            null,
            new BigDecimal("3800"),
            null,
            null,
            0,
            4,
            BigDecimal.ZERO,
            new BigDecimal("3750.5"),
            0L,
            4_368_560_000L,
            40L,
            List.of(1, 2, 4, 8, 16, 24, 32),
            null,
            null,
            new BigDecimal("3750.5"));

    MaterialTerminalPrices.Row row =
        MaterialTerminalPrices.rows(List.of(averaged), List.of(), NOW).getFirst();

    assertThat(row.averages().sellText()).isEqualTo("3.750,5");
    assertThat(row.averages().buyText()).isNull();
    assertThat(row.averages().scuBuy()).isNull();
    assertThat(row.averages().scuSell()).isEqualTo(4_368_560_000L);
    assertThat(row.averages().scuSellStock()).isEqualTo(40L);
    assertThat(row.containerRangeText()).isEqualTo("1–32");
    assertThat(row.containerListText()).isEqualTo("1, 2, 4, 8, 16, 24, 32");
  }

  /** A row without container sizes shows a dash and no list; a single size is not a range. */
  @Test
  void containerText_handlesNoneAndASingleSize() {
    MaterialTerminalPrices.Row none =
        MaterialTerminalPrices.rows(List.of(price("None", null, "90")), List.of(), NOW).getFirst();
    MaterialPriceDto single =
        new MaterialPriceDto(
            UUID.randomUUID(),
            "Single",
            null,
            new BigDecimal("90"),
            null,
            null,
            0,
            4,
            null,
            null,
            null,
            null,
            null,
            List.of(32),
            null,
            null,
            new BigDecimal("90"));

    assertThat(none.containerRangeText()).isEqualTo("–");
    assertThat(none.containerListText()).isNull();
    assertThat(
            MaterialTerminalPrices.rows(List.of(single), List.of(), NOW)
                .getFirst()
                .containerRangeText())
        .isEqualTo("32");
  }

  /**
   * One price of a terminal.
   *
   * @param terminal the terminal
   * @param buy the purchase price, or {@code null}
   * @param sell the sale price, or {@code null}
   * @return the price
   */
  private static MaterialPriceDto price(String terminal, String buy, String sell) {
    return price(terminal, buy, sell, null);
  }

  /**
   * One price of a terminal with the time UEX last updated it.
   *
   * @param terminal the terminal
   * @param buy the purchase price, or {@code null}
   * @param sell the sale price, or {@code null}
   * @param uexUpdatedAt the UEX update time, or {@code null}
   * @return the price
   */
  private static MaterialPriceDto price(
      String terminal, String buy, String sell, Instant uexUpdatedAt) {
    return price(terminal, buy, sell, buy, sell, uexUpdatedAt);
  }

  /**
   * One price of a terminal whose expected prices differ from the last reported ones.
   *
   * @param terminal the terminal
   * @param buy the last reported purchase price, or {@code null}
   * @param sell the last reported sale price, or {@code null}
   * @param expectedBuy the expected purchase price, or {@code null}
   * @param expectedSell the expected sale price, or {@code null}
   * @return the price
   */
  private static MaterialPriceDto expected(
      String terminal, String buy, String sell, String expectedBuy, String expectedSell) {
    return price(terminal, buy, sell, expectedBuy, expectedSell, null);
  }

  private static MaterialPriceDto price(
      String terminal,
      String buy,
      String sell,
      String expectedBuy,
      String expectedSell,
      Instant uexUpdatedAt) {
    return new MaterialPriceDto(
        UUID.randomUUID(),
        terminal,
        buy == null ? null : new BigDecimal(buy),
        sell == null ? null : new BigDecimal(sell),
        null,
        null,
        4,
        4,
        null,
        null,
        null,
        null,
        null,
        null,
        uexUpdatedAt,
        expectedBuy == null ? null : new BigDecimal(expectedBuy),
        expectedSell == null ? null : new BigDecimal(expectedSell));
  }

  /**
   * One matrix row of the material at a terminal.
   *
   * @param terminal the terminal
   * @param system the star system
   * @param planet the planet
   * @param city the city, or {@code null}
   * @param station the space station, or {@code null}
   * @return the matrix row
   */
  private static MaterialMatrixItemDto matrix(
      String terminal, String system, String planet, String city, String station) {
    return new MaterialMatrixItemDto(
        MATERIAL,
        "Quantanium",
        false,
        false,
        false,
        null,
        UUID.randomUUID(),
        terminal,
        terminal,
        system,
        null,
        null,
        city,
        station,
        null,
        planet,
        false,
        false,
        false);
  }
}
