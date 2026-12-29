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

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** How many price sides have a known range (REQ-TRADE-198). */
@SpringBootTest
@Transactional
class PriceRangeGaugesTest {

  private static final String LIVE_VERSION = "5.0.0";

  @Autowired private MaterialPriceRepository prices;
  @Autowired private ExternalSyncRunRepository runs;
  @Autowired private JdbcTemplate jdbc;

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private PriceRangeGauges gauges;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM material_price");
    jdbc.update("DELETE FROM external_sync_run WHERE aggregate = 'COMMODITY_PRICE_RANGE'");
    gauges = new PriceRangeGauges(prices, new LiveGameVersions(runs), registry);
  }

  @Test
  void everyPricedSideCountsOnceUnderWhatItsRangeTells() {
    liveVersionIsKnown();
    sellRow(LIVE_VERSION, "90", "110");
    sellRow(LIVE_VERSION, "100", "100");
    sellRow(LIVE_VERSION, "100", "100");
    sellRow(LIVE_VERSION, null, null);
    sellRow("4.10.3", "90", "110");
    sellRow(null, null, null);

    gauges.refresh();

    assertThat(sides("sell", "moved")).isEqualTo(1);
    assertThat(sides("sell", "flat")).isEqualTo(2);
    assertThat(sides("sell", "none")).isEqualTo(1);
    assertThat(sides("sell", "outdated")).isEqualTo(2);
    assertThat(sides("buy", "moved")).isZero();
  }

  @Test
  void aStateThatNoSideHasAnyLongerFallsBackToZero() {
    liveVersionIsKnown();
    sellRow(LIVE_VERSION, "90", "110");
    gauges.refresh();
    jdbc.update("UPDATE material_price SET range_sell_high = range_sell_low");

    gauges.refresh();

    assertThat(sides("sell", "moved")).isZero();
    assertThat(sides("sell", "flat")).isEqualTo(1);
  }

  @Test
  void beforeTheFirstRunNothingIsCounted() {
    sellRow(null, null, null);

    gauges.refresh();

    assertThat(sides("sell", "outdated")).isZero();
  }

  private double sides(@NotNull String side, @NotNull String state) {
    return registry
        .get("basetool.uex.price.ranges")
        .tag("side", side)
        .tag("state", state)
        .gauge()
        .value();
  }

  private void liveVersionIsKnown() {
    ExternalSyncRun run = new ExternalSyncRun();
    run.setId(UUID.randomUUID());
    run.setSourceSystem(SyncSourceSystem.UEX);
    run.setAggregate(SyncAggregate.COMMODITY_PRICE_RANGE);
    run.setGameVersion(LIVE_VERSION);
    run.setStartedAt(Instant.parse("2954-06-15T12:00:00Z"));
    run.setStatus(SyncRunStatus.SUCCESS);
    run.setSweepOutcome(SyncSweepOutcome.NOT_REQUIRED);
    runs.saveAndFlush(run);
  }

  private void sellRow(@Nullable String version, @Nullable String low, @Nullable String high) {
    UUID material = UUID.randomUUID();
    UUID terminal = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type) VALUES (?, ?, 'RAW', 'SCU')",
        material,
        "Range " + material);
    jdbc.update(
        "INSERT INTO terminal (id, name, hidden) VALUES (?, ?, FALSE)",
        terminal,
        "Range " + terminal);
    jdbc.update(
        "INSERT INTO material_price (id, material_id, terminal_id, price_buy, price_sell,"
            + " game_version, range_sell_low, range_sell_high) VALUES (?, ?, ?, 0, 100, ?, ?, ?)",
        UUID.randomUUID(),
        material,
        terminal,
        version,
        low == null ? null : new BigDecimal(low),
        high == null ? null : new BigDecimal(high));
  }
}
