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

import java.math.BigDecimal;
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
    reports.keepLastReportsOf(List.of(price));
    reports.keepLastReportsOf(List.of(price));
    lastReport(NOW.minusSeconds(3_600), "100");
    reports.keepLastReportsOf(List.of(price));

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
    reports.keepLastReportsOf(List.of(price));
    lastReport(null, "90");
    reports.keepLastReportsOf(List.of(price));
    lastReport(NOW.minus(Duration.ofDays(31)), "90");
    reports.keepLastReportsOf(List.of(price));
    reports.keepLastReportsOf(List.of());

    assertThat(kept()).isZero();
  }

  @Test
  void aReportIsDeletedAfterThirtyDays() {
    lastReport(NOW.minusSeconds(60), "90");
    reports.keepLastReportsOf(List.of(price));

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
    reports.keepLastReportsOf(List.of(price));

    jdbc.update("DELETE FROM material_price WHERE id = ?", price);

    assertThat(kept()).isZero();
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
