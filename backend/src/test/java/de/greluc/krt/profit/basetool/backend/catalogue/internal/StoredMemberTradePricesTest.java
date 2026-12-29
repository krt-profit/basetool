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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeSide;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MemberTradePrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MemberTradePrices;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Transactional;

/** Which prices of members are kept, and what of them (REQ-TRADE-199). */
@SpringBootTest
@Transactional
class StoredMemberTradePricesTest {

  private static final Instant NOW = Instant.parse("2954-06-15T23:59:00Z");

  @Autowired private TradePriceReportRepository rows;
  @Autowired private MemberPriceMetrics metrics;
  @Autowired private MemberTradePrices wired;
  @Autowired private JdbcTemplate jdbc;

  private UUID terminal;
  private UUID commodity;

  @BeforeEach
  void setUp() {
    terminal = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO terminal (id, name, hidden) VALUES (?, ?, FALSE)",
        terminal,
        "Member " + terminal);
    commodity = priced("40", "100");
  }

  @Test
  @DisplayName("a day keeps the lowest and the highest price of each side")
  void aDaySpansItsPrices() {
    at(NOW).add(terminal, List.of(sold("92"), sold("95"), bought("41")));
    at(NOW).add(terminal, List.of(sold("110")));
    at(NOW).add(terminal, List.of(sold("99")));

    assertThat(days()).containsExactly("BUY 2954-06-15 41-41", "SELL 2954-06-15 92-110");
  }

  @Test
  @DisplayName("the next UTC day has a span of its own")
  void eachDayIsKeptOnItsOwn() {
    at(NOW).add(terminal, List.of(sold("92")));
    at(NOW.plusSeconds(60)).add(terminal, List.of(sold("110")));

    assertThat(days()).containsExactly("SELL 2954-06-15 92-92", "SELL 2954-06-16 110-110");
  }

  @Test
  @DisplayName("a price counts up to 25 % below and above the last known one")
  void aPriceFarFromTheLastKnownOneIsLeftOut() {
    at(NOW).add(terminal, List.of(sold("74.99"), sold("125.01"), sold("0"), bought("100")));

    assertThat(days()).isEmpty();

    at(NOW).add(terminal, List.of(sold("75"), sold("125"), sold("1000")));

    assertThat(days()).containsExactly("SELL 2954-06-15 75-125");
  }

  @Test
  @DisplayName("a price without a last known one is left out")
  void aPriceWithoutALastKnownOneIsLeftOut() {
    UUID onlySold = priced(null, "100");
    UUID free = priced("0", "100");

    at(NOW)
        .add(
            terminal,
            List.of(
                price(onlySold, MapTradeSide.BUY, "100"),
                price(free, MapTradeSide.BUY, "0"),
                price(UUID.randomUUID(), MapTradeSide.SELL, "100")));
    at(NOW).add(UUID.randomUUID(), List.of(sold("100")));
    at(NOW).add(terminal, List.of());

    assertThat(days()).isEmpty();
  }

  @Test
  @DisplayName("the days go with their price row")
  void theDaysGoWithTheirPriceRow() {
    at(NOW).add(terminal, List.of(sold("92")));

    jdbc.update("DELETE FROM material_price WHERE material_id = ?", commodity);

    assertThat(days()).isEmpty();
  }

  @Test
  @DisplayName("the prices are only kept together with what the caller writes")
  void thePricesNeedTheTransactionOfTheCaller() {
    TestTransaction.end();

    assertThatThrownBy(() -> wired.add(UUID.randomUUID(), List.of(sold("92"))))
        .isInstanceOf(IllegalTransactionStateException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT EXISTS (SELECT FROM terminal WHERE id = ?)", Boolean.class, terminal))
        .isFalse();
  }

  @NotNull
  private MemberTradePrices at(@NotNull Instant now) {
    return new StoredMemberTradePrices(rows, metrics, Clock.fixed(now, ZoneOffset.UTC));
  }

  @NotNull
  private MemberTradePrice sold(@NotNull String price) {
    return price(commodity, MapTradeSide.SELL, price);
  }

  @NotNull
  private MemberTradePrice bought(@NotNull String price) {
    return price(commodity, MapTradeSide.BUY, price);
  }

  @NotNull
  private static MemberTradePrice price(
      @NotNull UUID commodity, @NotNull MapTradeSide side, @NotNull String price) {
    return new MemberTradePrice(commodity, side, new BigDecimal(price));
  }

  @NotNull
  private UUID priced(String buy, @NotNull String sell) {
    UUID material = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type) VALUES (?, ?, 'RAW', 'SCU')",
        material,
        "Member " + material);
    jdbc.update(
        "INSERT INTO material_price (id, material_id, terminal_id, price_buy, price_sell)"
            + " VALUES (?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        material,
        terminal,
        buy == null ? null : new BigDecimal(buy),
        new BigDecimal(sell));
    return material;
  }

  @NotNull
  private List<String> days() {
    return jdbc.query(
        "SELECT d.side, d.day, d.lowest, d.highest FROM trade_price_member_day d"
            + " JOIN material_price p ON p.id = d.material_price_id"
            + " WHERE p.terminal_id = ? ORDER BY d.side, d.day",
        (row, _) ->
            String.join(
                " ",
                row.getString("side"),
                row.getString("day"),
                String.join(
                    "-",
                    Arrays.asList(
                        row.getBigDecimal("lowest").stripTrailingZeros().toPlainString(),
                        row.getBigDecimal("highest").stripTrailingZeros().toPlainString()))),
        terminal);
  }
}
