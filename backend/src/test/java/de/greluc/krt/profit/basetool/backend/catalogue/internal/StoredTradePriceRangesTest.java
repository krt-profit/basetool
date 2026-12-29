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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange.Side;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange.State;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Which reports count for the price range of a row (REQ-TRADE-199). */
@SpringBootTest
@Transactional
class StoredTradePriceRangesTest {

  private static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");
  private static final String OLD_VERSION = "4.10.3";
  private static final String LIVE_VERSION = "5.0.0";

  @Autowired private TradePriceReportRepository rows;
  @Autowired private ExternalSyncRunRepository runs;
  @Autowired private JdbcTemplate jdbc;

  private StoredTradePriceRanges ranges;
  private UUID terminal;
  private UUID commodity;
  private UUID price;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM external_sync_run WHERE aggregate = 'COMMODITY_PRICE_RANGE'");
    ranges =
        new StoredTradePriceRanges(
            rows,
            new TradePriceReports(rows, Clock.fixed(NOW, ZoneOffset.UTC)),
            new LiveGameVersions(runs));
    terminal = UUID.randomUUID();
    commodity = UUID.randomUUID();
    price = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO terminal (id, name, hidden) VALUES (?, ?, FALSE)",
        terminal,
        "Range " + terminal);
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type) VALUES (?, ?, 'RAW', 'SCU')",
        commodity,
        "Range " + commodity);
    jdbc.update(
        "INSERT INTO material_price (id, material_id, terminal_id, price_buy, price_sell,"
            + " date_modified) VALUES (?, ?, ?, 0, 100, ?::timestamptz)",
        price,
        commodity,
        terminal,
        daysAgo(1).toString());
  }

  @Test
  @DisplayName("UEX's range and the own reports of the live version join")
  void theRangeSpansUexAndTheOwnReports() {
    liveSince(daysAgo(20));
    uexRange(LIVE_VERSION, daysAgo(20), "95", "105");
    report(daysAgo(18), "90");
    report(daysAgo(1), "100");

    TradePriceRange range = range(null);

    assertThat(range.sell().state()).isEqualTo(State.MOVED);
    assertThat(range.sell().low()).isEqualByComparingTo("90");
    assertThat(range.sell().high()).isEqualByComparingTo("105");
    assertThat(range.buy()).isEqualTo(Side.UNKNOWN);
    assertThat(range.beforePatch()).isFalse();
    assertThat(range.commodityId()).isEqualTo(commodity);
  }

  @Test
  @DisplayName("each side has its own range")
  void theTwoSidesKeepApart() {
    liveSince(daysAgo(20));
    uexRange(LIVE_VERSION, daysAgo(20), "95", "105");
    jdbc.update(
        "UPDATE material_price SET range_buy_low = 40, range_buy_high = 60 WHERE id = ?", price);
    report(daysAgo(2), "35", "110");
    report(daysAgo(1), "50", "100");

    TradePriceRange range = range(null);

    assertThat(range.buy().state()).isEqualTo(State.MOVED);
    assertThat(range.buy().low()).isEqualByComparingTo("35");
    assertThat(range.buy().high()).isEqualByComparingTo("60");
    assertThat(range.sell().low()).isEqualByComparingTo("95");
    assertThat(range.sell().high()).isEqualByComparingTo("110");
  }

  @Test
  @DisplayName("three equal own reports call a price unmoved, two do not")
  void anUnmovedPriceNeedsThreeOwnReports() {
    liveSince(daysAgo(20));
    uexRange(LIVE_VERSION, daysAgo(20), "100", "100");
    report(daysAgo(3), "100");
    report(daysAgo(2), "100");

    assertThat(range(null).sell()).isEqualTo(Side.UNKNOWN);

    report(daysAgo(1), "100");

    assertThat(range(null).sell().state()).isEqualTo(State.UNMOVED);
    assertThat(range(null).sell().low()).isEqualByComparingTo("100");
  }

  @Test
  @DisplayName("reports from before the row's game version do not count")
  void reportsOfAnEarlierVersionDoNotCount() {
    liveSince(daysAgo(5));
    uexRange(LIVE_VERSION, daysAgo(4), "95", "105");
    report(daysAgo(6), "10");

    assertThat(range(null).sell().low()).isEqualByComparingTo("95");
  }

  @Test
  @DisplayName("reports from before the recorded patch do not count")
  void reportsFromBeforeTheRecordedPatchDoNotCount() {
    liveSince(daysAgo(10));
    uexRange(LIVE_VERSION, daysAgo(10), null, null);
    report(daysAgo(8), "10");
    report(daysAgo(2), "90");
    report(daysAgo(1), "100");

    assertThat(range(null).sell().low()).isEqualByComparingTo("10");
    assertThat(range(daysAgo(3)).sell().low()).isEqualByComparingTo("90");
  }

  @Test
  @DisplayName("reports older than 30 days do not count, however old the patch is")
  void reportsOlderThanThirtyDaysDoNotCount() {
    liveSince(daysAgo(50));
    uexRange(LIVE_VERSION, daysAgo(50), null, null);
    report(daysAgo(31), "10");
    report(daysAgo(29), "90");
    report(daysAgo(1), "100");

    assertThat(range(daysAgo(50)).sell().low()).isEqualByComparingTo("90");
  }

  @Test
  @DisplayName("a row nobody reported since the patch shows no range and says so")
  void aRowFromBeforeThePatchHasNoRange() {
    liveSince(daysAgo(0).minusSeconds(3_600));
    uexRange(OLD_VERSION, daysAgo(20), "80", "120");
    report(daysAgo(2), "80");
    report(daysAgo(1), "100");

    TradePriceRange range = range(null);

    assertThat(range.sell()).isEqualTo(Side.UNKNOWN);
    assertThat(range.beforePatch()).isTrue();
  }

  @Test
  @DisplayName("a report since the live version was seen counts before UEX's range is read again")
  void aReportAfterThePatchEndsTheMark() {
    liveSince(daysAgo(2));
    uexRange(OLD_VERSION, daysAgo(20), "80", "120");
    report(daysAgo(3), "80");
    report(daysAgo(1), "100");

    TradePriceRange range = range(null);

    assertThat(range.beforePatch()).isFalse();
    assertThat(range.sell()).isEqualTo(Side.UNKNOWN);
  }

  @Test
  @DisplayName("a version counts as the live one although no run that names it read every terminal")
  void incompleteRunsNameTheLiveVersionToo() {
    rangeRun(OLD_VERSION, daysAgo(10));
    rangeRun(LIVE_VERSION, daysAgo(0).minusSeconds(3_600), SyncRunStatus.PARTIAL);
    rangeRun(LIVE_VERSION, daysAgo(0).minusSeconds(1_800), SyncRunStatus.PARTIAL);
    uexRange(LIVE_VERSION, daysAgo(1), "95", "105");

    assertThat(range(null).sell().low()).isEqualByComparingTo("95");

    uexRange(OLD_VERSION, daysAgo(20), "80", "120");

    assertThat(range(null).sell()).isEqualTo(Side.UNKNOWN);
    assertThat(range(null).beforePatch()).isTrue();
  }

  @Test
  @DisplayName("a version named too early and again later counts from the later time")
  void aVersionNamedAgainCountsFromItsLastReturn() {
    rangeRun(OLD_VERSION, daysAgo(10));
    rangeRun(LIVE_VERSION, daysAgo(9));
    rangeRun(OLD_VERSION, daysAgo(8));
    rangeRun(LIVE_VERSION, daysAgo(2));
    rangeRun(LIVE_VERSION, daysAgo(1));
    uexRange(OLD_VERSION, daysAgo(20), "80", "120");
    report(daysAgo(5), "80");
    report(daysAgo(4), "100");
    jdbc.update(
        "UPDATE material_price SET date_modified = ?::timestamptz WHERE id = ?",
        daysAgo(4).toString(),
        price);

    TradePriceRange range = range(null);

    assertThat(range.beforePatch()).isTrue();
    assertThat(range.sell()).isEqualTo(Side.UNKNOWN);
  }

  @Test
  @DisplayName("reports from before a version that no run named yet do not count")
  void reportsFromBeforeANewerVersionOfTheRowDoNotCount() {
    rangeRun(OLD_VERSION, daysAgo(20));
    uexRange(LIVE_VERSION, daysAgo(2), "95", "105");
    report(daysAgo(3), "10");
    report(daysAgo(2), "90");
    report(daysAgo(1), "100");

    TradePriceRange range = range(null);

    assertThat(range.sell().low()).isEqualByComparingTo("90");
    assertThat(range.sell().high()).isEqualByComparingTo("100");
    assertThat(range.beforePatch()).isFalse();
  }

  @Test
  @DisplayName(
      "before the first range run the own reports count and nothing is from before a patch")
  void beforeTheFirstRangeRunTheOwnReportsCount() {
    report(daysAgo(2), "90");
    report(daysAgo(1), "100");

    TradePriceRange range = range(null);

    assertThat(range.sell().state()).isEqualTo(State.MOVED);
    assertThat(range.beforePatch()).isFalse();
  }

  @Test
  @DisplayName("members' prices widen the range of their side")
  void membersPricesWidenTheRange() {
    liveSince(daysAgo(20));
    uexRange(LIVE_VERSION, daysAgo(20), "95", "105");
    report(daysAgo(1), "100");
    memberDay("SELL", 2, "92", "110");
    memberDay("BUY", 2, "40", "45");

    TradePriceRange range = range(null);

    assertThat(range.sell().low()).isEqualByComparingTo("92");
    assertThat(range.sell().high()).isEqualByComparingTo("110");
    assertThat(range.buy().low()).isEqualByComparingTo("40");
    assertThat(range.buy().high()).isEqualByComparingTo("45");
  }

  @Test
  @DisplayName("members' prices show a movement, but never that a price is unmoved")
  void membersPricesCountAsNoReport() {
    liveSince(daysAgo(20));
    uexRange(LIVE_VERSION, daysAgo(20), null, null);
    memberDay("SELL", 3, "92", "92");
    memberDay("SELL", 2, "92", "92");
    memberDay("SELL", 1, "92", "92");

    assertThat(range(null).sell()).isEqualTo(Side.UNKNOWN);

    report(daysAgo(1), "100");

    assertThat(range(null).sell().state()).isEqualTo(State.MOVED);
    assertThat(range(null).sell().low()).isEqualByComparingTo("92");
    assertThat(range(null).sell().high()).isEqualByComparingTo("100");
  }

  @Test
  @DisplayName("a day of members' prices counts when all of it lies after the patch")
  void theDayOfThePatchDoesNotCount() {
    liveSince(daysAgo(20));
    uexRange(LIVE_VERSION, daysAgo(20), "95", "105");
    memberDay("SELL", 3, "80", "120");
    memberDay("SELL", 2, "92", "110");

    assertThat(range(daysAgo(3)).sell().low()).isEqualByComparingTo("92");
    assertThat(range(daysAgo(4)).sell().low()).isEqualByComparingTo("80");
    assertThat(range(daysAgo(1)).sell().low()).isEqualByComparingTo("95");
  }

  @Test
  @DisplayName("members' prices from before the row's game version do not count")
  void membersPricesOfAnEarlierVersionDoNotCount() {
    liveSince(daysAgo(5));
    uexRange(LIVE_VERSION, daysAgo(4), "95", "105");
    memberDay("SELL", 5, "80", "120");

    assertThat(range(null).sell().low()).isEqualByComparingTo("95");
  }

  @Test
  void aLiveRowWithoutAReportDateExcludesPricesFromBeforeThePatch() {
    liveSince(daysAgo(3));
    uexRange(LIVE_VERSION, null, "95", "105");
    report(daysAgo(5), "20");
    memberDay("SELL", 4, "80", "120");
    report(daysAgo(1), "90");

    TradePriceRange range = range(null);

    assertThat(range.sell().low()).isEqualByComparingTo("90");
    assertThat(range.sell().high()).isEqualByComparingTo("105");
  }

  @Test
  @DisplayName("other terminals and rows without a price are left out")
  void onlyPricedRowsOfTheTerminalsAreAnswered() {
    assertThat(ranges.at(Set.of(UUID.randomUUID()), null)).isEmpty();
    assertThat(ranges.at(Set.of(), null)).isEmpty();

    jdbc.update("UPDATE material_price SET price_sell = NULL WHERE id = ?", price);

    assertThat(ranges.at(Set.of(terminal), null)).isEmpty();
  }

  private TradePriceRange range(@Nullable Instant patchLiveSince) {
    assertThat(ranges.at(Set.of(terminal), patchLiveSince)).hasSize(1);
    return ranges.at(Set.of(terminal), patchLiveSince).getFirst();
  }

  private void liveSince(@NotNull Instant firstSeen) {
    rangeRun(OLD_VERSION, firstSeen.minusSeconds(21_600));
    rangeRun(LIVE_VERSION, firstSeen);
    rangeRun(LIVE_VERSION, firstSeen.plusSeconds(1_800));
  }

  private void rangeRun(@NotNull String version, @NotNull Instant startedAt) {
    rangeRun(version, startedAt, SyncRunStatus.SUCCESS);
  }

  private void rangeRun(
      @NotNull String version, @NotNull Instant startedAt, @NotNull SyncRunStatus status) {
    ExternalSyncRun run = new ExternalSyncRun();
    run.setId(UUID.randomUUID());
    run.setSourceSystem(SyncSourceSystem.UEX);
    run.setAggregate(SyncAggregate.COMMODITY_PRICE_RANGE);
    run.setGameVersion(version);
    run.setStartedAt(startedAt);
    run.setStatus(status);
    run.setSweepOutcome(SyncSweepOutcome.NOT_REQUIRED);
    runs.saveAndFlush(run);
  }

  private void uexRange(
      @NotNull String version,
      @Nullable Instant since,
      @Nullable String low,
      @Nullable String high) {
    jdbc.update(
        "UPDATE material_price SET game_version = ?, game_version_since = ?::timestamptz,"
            + " range_sell_low = ?, range_sell_high = ? WHERE id = ?",
        version,
        since == null ? null : since.toString(),
        low == null ? null : new BigDecimal(low),
        high == null ? null : new BigDecimal(high),
        price);
  }

  private void memberDay(
      @NotNull String side, int daysAgo, @NotNull String lowest, @NotNull String highest) {
    rows.widenMemberDay(
        price,
        side,
        LocalDate.ofInstant(daysAgo(daysAgo), ZoneOffset.UTC),
        new BigDecimal(lowest),
        new BigDecimal(highest));
  }

  private void report(@NotNull Instant reportedAt, @NotNull String sell) {
    report(reportedAt, "0", sell);
  }

  private void report(@NotNull Instant reportedAt, @NotNull String buy, @NotNull String sell) {
    jdbc.update(
        "INSERT INTO trade_price_report (material_price_id, reported_at, price_buy, price_sell)"
            + " VALUES (?, ?::timestamptz, ?, ?)",
        price,
        reportedAt.toString(),
        new BigDecimal(buy),
        new BigDecimal(sell));
  }

  private static Instant daysAgo(int days) {
    return NOW.minus(Duration.ofDays(days));
  }
}
