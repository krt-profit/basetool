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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Which price reports are kept and for how long (REQ-TRADE-199). */
@SpringBootTest
@Transactional
class TradePriceReportsTest {

  private static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");

  @Autowired private TradePriceReportRepository rows;
  @Autowired private JdbcTemplate jdbc;

  private TradePriceReports reports;
  private UUID price;

  @BeforeEach
  void setUp() {
    reports = reportsAt(NOW);
    UUID terminal = UUID.randomUUID();
    UUID material = UUID.randomUUID();
    price = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO terminal (id, name, hidden) VALUES (?, ?, FALSE)",
        terminal,
        "Report " + terminal);
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type) VALUES (?, ?, 'RAW', 'SCU')",
        material,
        "Report " + material);
    jdbc.update(
        "INSERT INTO material_price (id, material_id, terminal_id) VALUES (?, ?, ?)",
        price,
        material,
        terminal);
  }

  @Test
  void eachReportIsKeptOnceWithItsPrices() {
    lastReport(NOW.minusSeconds(7_200), "90");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    lastReport(NOW.minusSeconds(3_600), "100");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);

    assertThat(
            jdbc.queryForList(
                "SELECT price_sell FROM trade_price_report WHERE material_price_id = ?"
                    + " ORDER BY reported_at",
                BigDecimal.class,
                price))
        .usingElementComparator(BigDecimal::compareTo)
        .containsExactly(new BigDecimal("90"), new BigDecimal("100"));
  }

  @Test
  void aRowWithoutAPriceOrWithAnOldReportIsNotKept() {
    lastReport(NOW.minusSeconds(3_600), "0");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    lastReport(null, "90");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    lastReport(NOW.minus(Duration.ofDays(31)), "90");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    reports.keepLastReportsOf(List.of(), LiveGameVersion.UNKNOWN);

    assertThat(kept()).isZero();
  }

  @Test
  void aReportIsDeletedAfterThirtyDays() {
    lastReport(NOW.minusSeconds(60), "90");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);

    reportsAt(NOW.plus(Duration.ofDays(30)).minusSeconds(120)).deleteExpired();
    assertThat(kept()).isEqualTo(1);

    reportsAt(NOW.plus(Duration.ofDays(30))).deleteExpired();
    assertThat(kept()).isZero();
  }

  @Test
  void aDayOfMembersPricesIsDeletedThirtyDaysAfterItBegan() {
    LocalDate day = LocalDate.ofInstant(NOW, ZoneOffset.UTC);
    rows.widenMemberDay(price, "SELL", day, BigDecimal.ONE, BigDecimal.TEN);
    Instant began = day.atStartOfDay(ZoneOffset.UTC).toInstant();

    reportsAt(began.plus(Duration.ofDays(30)).minusSeconds(1)).deleteExpired();
    assertThat(memberDays()).isEqualTo(1);

    reportsAt(began.plus(Duration.ofDays(30))).deleteExpired();
    assertThat(memberDays()).isZero();
  }

  @Test
  void theReportsGoWithTheirPriceRow() {
    lastReport(NOW.minusSeconds(60), "90");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);

    jdbc.update("DELETE FROM material_price WHERE id = ?", price);

    assertThat(kept()).isZero();
    assertThat(observations()).isZero();
  }

  @Test
  void initialisingObservationsOnAPricedCatalogueLeavesNoInventedReceipts() throws IOException {
    lastReport(NOW.minusSeconds(10), "25");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    jdbc.execute("DROP TABLE trade_market_observation");
    jdbc.execute(
        new ClassPathResource("db/migration/V806__trade_market_observation.sql")
            .getContentAsString(StandardCharsets.UTF_8));
    assertThat(kept()).isOne();
    assertThat(observations()).isZero();

    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    assertThat(observations()).isOne();
    assertThat(kept()).isOne();
  }

  @Test
  void quantityOnlyCorrectionsKeepTheirReceiptOrderAtOneReportTime() {
    Instant source = NOW.minus(Duration.ofHours(2));
    lastReport(source, "90");
    Long[] demand = {4_000_000_000L, 4_000_000_000L, 0L, null, 4_000_000_000L};
    for (int step = 0; step < demand.length; step++) {
      jdbc.update("UPDATE material_price SET scu_sell = ? WHERE id = ?", demand[step], price);
      reportsAt(NOW.plusSeconds(step)).keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    }

    assertThat(
            jdbc.queryForList(
                """
                SELECT scu_sell FROM trade_market_observation
                 WHERE material_price_id = ? AND reported_at = ? ORDER BY observation_id
                """,
                Long.class,
                price,
                Timestamp.from(source)))
        .containsExactly(4_000_000_000L, 0L, null, 4_000_000_000L);
    assertThat(
            jdbc.queryForList(
                """
                SELECT first_seen_at FROM trade_market_observation
                 WHERE material_price_id = ? ORDER BY observation_id
                """,
                Timestamp.class,
                price))
        .extracting(Timestamp::toInstant)
        .containsExactly(NOW, NOW.plusSeconds(2), NOW.plusSeconds(3), NOW.plusSeconds(4));
    assertThat(kept()).isOne();
  }

  @Test
  void correctingSupplyAndPricePreservesTheOriginalPriceReport() {
    lastReport(NOW, "90");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    jdbc.update("UPDATE material_price SET scu_buy = 7 WHERE id = ?", price);
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    lastReport(NOW, "95");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);

    assertThat(
            jdbc.queryForList(
                """
                SELECT price_sell FROM trade_market_observation
                 WHERE material_price_id = ? AND scu_buy = 7 ORDER BY observation_id
                """,
                BigDecimal.class,
                price))
        .usingElementComparator(BigDecimal::compareTo)
        .containsExactly(new BigDecimal("90"), new BigDecimal("95"));
    assertThat(
            jdbc.queryForObject(
                "SELECT price_sell FROM trade_price_report WHERE material_price_id = ?",
                BigDecimal.class,
                price))
        .isEqualByComparingTo("90");
  }

  @Test
  void firstReceiptAndLaterRevisionsKeepTheirOwnEvidence() {
    lastReport(null, "0");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    assertThat(observations()).isOne();
    jdbc.update(
        """
        UPDATE material_price SET price_buy = 6, price_buy_avg = 5, price_sell = 10,
            price_sell_avg = 11, scu_buy = 32, scu_sell = 0, scu_sell_stock = 4,
            scu_buy_avg = 31, scu_sell_avg = 30, scu_sell_stock_avg = 3,
            inventory_grade_buy = 5, inventory_grade_sell = 1, container_sizes = ARRAY[8,16],
            game_version = '5.0.0', game_version_since = ?
        WHERE id = ?
        """,
        Timestamp.from(NOW),
        price);
    LiveGameVersion version = new LiveGameVersion("5.0.0", NOW);
    reports.keepLastReportsOf(List.of(price), version);
    reports.keepLastReportsOf(List.of(price), version);
    assertThat(
            jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM trade_market_observation o
                 JOIN material_price p ON o.material_price_id = p.id
                WHERE p.id = ? AND o.material_id = p.material_id AND o.terminal_id = p.terminal_id
                  AND o.price_buy = 6 AND o.price_buy_avg = 5 AND o.price_sell = 10
                  AND o.price_sell_avg = 11 AND o.scu_buy = 32 AND o.scu_sell = 0
                  AND o.scu_sell_stock = 4 AND o.scu_buy_avg = 31 AND o.scu_sell_avg = 30
                  AND o.scu_sell_stock_avg = 3 AND o.inventory_grade_buy = 5
                  AND o.inventory_grade_sell = 1 AND o.container_sizes = ARRAY[8,16]
                  AND o.game_version = '5.0.0' AND o.game_version_since = ?
                  AND o.live_version = '5.0.0' AND o.live_since = ? AND o.reported_at IS NULL
                """,
                Integer.class,
                price,
                Timestamp.from(NOW),
                Timestamp.from(NOW)))
        .isOne();

    jdbc.update("UPDATE material_price SET container_sizes = ARRAY[16] WHERE id = ?", price);
    reports.keepLastReportsOf(List.of(price), version);
    jdbc.update("UPDATE material_price SET inventory_grade_buy = 6 WHERE id = ?", price);
    reports.keepLastReportsOf(List.of(price), version);
    jdbc.update("UPDATE material_price SET price_buy_avg = 9 WHERE id = ?", price);
    reports.keepLastReportsOf(List.of(price), version);
    assertThat(observations()).isEqualTo(5);
    assertThat(kept()).isZero();
  }

  @Test
  void aLateReceiptExpiresAfterThirtyDaysWithoutExtendingThePriceRange() {
    lastReport(NOW.minus(Duration.ofDays(10)), "90");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    reportsAt(NOW.plus(Duration.ofDays(25)))
        .keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);

    Instant cutoff = NOW.plus(Duration.ofDays(30));
    reportsAt(cutoff).deleteExpired();
    assertThat(kept()).isZero();
    assertThat(observations()).isOne();
    reportsAt(cutoff.plusSeconds(1)).deleteExpired();
    assertThat(observations()).isZero();
  }

  @Test
  void aNewWindowStartsOnReceiptEvenIfTheExpiryJobHasNotRunYet() {
    lastReport(NOW, "90");
    reports.keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    Instant boundary = NOW.plus(Duration.ofDays(30));
    reportsAt(boundary).keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    assertThat(observations()).isOne();

    Instant next = boundary.plusSeconds(1);
    reportsAt(next).keepLastReportsOf(List.of(price), LiveGameVersion.UNKNOWN);
    assertThat(observations()).isEqualTo(2);

    reportsAt(next.plusSeconds(1)).deleteExpired();
    assertThat(observations()).isOne();
    assertThat(
            jdbc.queryForObject(
                "SELECT first_seen_at FROM trade_market_observation WHERE material_price_id = ?",
                Timestamp.class,
                price))
        .isEqualTo(Timestamp.from(next));
  }

  private int observations() {
    return rowsOf("trade_market_observation");
  }

  private TradePriceReports reportsAt(@NotNull Instant now) {
    return new TradePriceReports(rows, Clock.fixed(now, ZoneOffset.UTC));
  }

  private void lastReport(@Nullable Instant reportedAt, @NotNull String sell) {
    jdbc.update(
        "UPDATE material_price SET price_sell = ?, date_modified = ?::timestamptz WHERE id = ?",
        new BigDecimal(sell),
        reportedAt == null ? null : reportedAt.toString(),
        price);
  }

  private int kept() {
    return rowsOf("trade_price_report");
  }

  private int memberDays() {
    return rowsOf("trade_price_member_day");
  }

  private int rowsOf(@NotNull String table) {
    Integer count =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM " + table + " WHERE material_price_id = ?", Integer.class, price);
    return count == null ? 0 : count;
  }
}
