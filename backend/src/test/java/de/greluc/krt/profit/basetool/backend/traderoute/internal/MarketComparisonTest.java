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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static de.greluc.krt.profit.basetool.backend.traderoute.internal.MarketForecast.PriceRule;
import static de.greluc.krt.profit.basetool.backend.traderoute.internal.MarketForecast.SupplyRule;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Local market replay with synthetic observations only. */
class MarketComparisonTest {
  private static final Instant START = Instant.parse("2026-03-01T10:00:00Z");
  private static final String SECOND = "ffffffff-ffff-ffff-ffff-ffffffffffff";
  private static final MarketComparison.Settings SETTINGS =
      new MarketComparison.Settings(Duration.ofHours(1), Duration.ofMinutes(10), 256);
  private final List<MarketReplay.Result> groups = new ArrayList<>();

  @Test
  void comparesSeparatePricesAndOnlyMeasuresSupplyOnPurchase() throws IOException {
    compare(
        both(0, 100, 100, 10),
        both(60, 25, 110, 10),
        both(120, 90, 120, 10).put("price_buy_avg", 102),
        both(180, 30, 130, 9).put("scu_sell", 600));
    MarketScore buy = score(TradeSide.PURCHASE);
    assertThat(buy.getOffers()).isEqualTo(4);
    assertThat(buy.getMatched()).isEqualTo(3);
    assertThat(buy.getSparsePrices()).isEqualTo(2);
    assertThat(buy.getPriceErrors().get(PriceRule.EXPECTED).getAbsoluteCents()).isEqualTo(2800);
    assertThat(buy.getPriceErrors().get(PriceRule.LAST).getAdverseCents()).isEqualTo(1000);
    assertThat(buy.getPriceErrors().get(PriceRule.MEDIAN).getAdverseCents()).isEqualTo(2000);
    var stock = buy.getSupplyErrors();
    assertThat(stock.get(SupplyRule.LAST).getMissingScu()).isEqualTo(60);
    assertThat(stock.get(SupplyRule.LAST).getShortfalls()).isEqualTo(1);
    assertThat(stock.get(SupplyRule.LAST).getCoveredScu()).isEqualTo(30);
    assertThat(stock.get(SupplyRule.LOWER_QUARTILE).getCoveredScu()).isEqualTo(25);
    assertThat(stock.get(SupplyRule.MINIMUM).getUnusedScu()).isEqualTo(5);
    MarketScore sale = score(TradeSide.SALE);
    assertThat(sale.getPriceErrors().get(PriceRule.EXPECTED).getMarginBreaches()).isEqualTo(1);
    assertThat(sale.getDemandUnconfirmed()).isEqualTo(3);
    assertThat(sale.getSupplyErrors()).isEmpty();
  }

  @Test
  void separatesTheSecondLowestOfFiveFromTheMinimumAndCapsEveryPlanAtTheHold() throws IOException {
    compare(buy(0, 40), buy(10, 80), buy(20, 60), buy(30, 120), buy(40, 700), buy(110, 90));
    var totals = score(TradeSide.PURCHASE).getSupplyErrors();
    assertThat(totals.get(SupplyRule.LAST).getSamples()).isEqualTo(1);
    assertThat(totals.get(SupplyRule.LAST).getPlannedScu()).isEqualTo(256);
    assertThat(totals.get(SupplyRule.LOWER_QUARTILE).getPlannedScu()).isEqualTo(60);
    assertThat(totals.get(SupplyRule.MINIMUM).getPlannedScu()).isEqualTo(40);
  }

  @ParameterizedTest
  @ValueSource(longs = {2_000_000_000L, 100_000_000_000_000_000L})
  void implausiblePricesAreNeitherOutcomesNorMedianInputsButTheirStockCounts(long price)
      throws IOException {
    compare(
        both(0, 80, 10, 10),
        both(60, 70, 20, 20),
        both(120, 60, 30, 30),
        both(180, 10, price, price),
        both(240, 60, 1_000_000_000, 1_000_000_000),
        both(300, 30, 25, 25));
    assertThat(groups)
        .hasSize(2)
        .allSatisfy(group -> {
          MarketScore score = group.score();
          assertThat(score.getMissingPrice()).isOne();
          var median = score.getPriceErrors().get(PriceRule.MEDIAN);
          assertThat(median.getSamples()).isOne();
          assertThat(median.getAbsoluteCents()).isZero();
        });
    var supply = score(TradeSide.PURCHASE).getSupplyErrors();
    assertThat(supply.get(SupplyRule.LAST).getCoveredScu()).isEqualTo(40);
    assertThat(supply.get(SupplyRule.MINIMUM).getPlannedScu()).isEqualTo(70);
  }

  @Test
  void aLateCorrectionChangesTheNextWindowButNeverAPendingPlanOrItsOutcome() throws IOException {
    var counts =
        compare(
            buy(0, 30),
            buy(60, 50),
            buy(120, 80),
            buy(140, 5).put("reported_at", at(120)).put("price_buy", 1000),
            buy(180, 70),
            buy(200, 20).put("reported_at", at(180)),
            buy(240, 60));
    assertThat(counts.revisions()).isEqualTo(2);
    MarketScore score = score(TradeSide.PURCHASE);
    assertThat(score.getOffers()).isEqualTo(5);
    assertThat(score.getPriceErrors().get(PriceRule.LAST).getAbsoluteCents()).isZero();
    assertThat(score.getSupplyErrors().get(SupplyRule.LAST).getPlannedScu()).isEqualTo(150);
    assertThat(score.getSupplyErrors().get(SupplyRule.LAST).getCoveredScu()).isEqualTo(130);
    assertThat(score.getSupplyErrors().get(SupplyRule.MINIMUM).getPlannedScu()).isEqualTo(35);
  }

  @Test
  void zeroGradeOneAndMissingSupplyHaveDifferentConsequences() throws IOException {
    compare(
        buy(0, 40),
        buy(60, 30),
        buy(120, 20),
        buy(180, 120).put("inventory_grade_buy", 1).putNull("price_buy"),
        buy(240, 30),
        buy(300, 50).putNull("scu_buy"),
        buy(360, 80),
        buy(420, 60));
    MarketScore score = score(TradeSide.PURCHASE);
    assertThat(score.getMissingSupply()).isEqualTo(1);
    assertThat(score.getMissingPrice()).isEqualTo(1);
    var totals = score.getSupplyErrors();
    assertThat(totals.get(SupplyRule.LAST).getSamples()).isEqualTo(2);
    assertThat(totals.get(SupplyRule.LAST).getMissingScu()).isEqualTo(40);
    assertThat(totals.get(SupplyRule.MINIMUM).getZeroPlans()).isEqualTo(1);
    assertThat(totals.get(SupplyRule.MINIMUM).getUnusedScu()).isEqualTo(60);
  }

  @Test
  void measuresTheWindowFromReceiptToReportedTimeAndSeparatesReportAge() throws IOException {
    compare(
        buy(0, 50),
        buy(60, 80),
        buy(150, 90).put("reported_at", at(85)),
        buy(185, 40),
        buy(300, 70).put("reported_at", at(220)));
    assertThat(groups)
        .extracting(MarketReplay.Result::reportAge)
        .containsExactly(MarketReplay.Age.UP_TO_1H, MarketReplay.Age.UP_TO_6H);
    MarketScore delayed = groups.getLast().score();
    assertThat(delayed.getMatched()).isOne();
    assertThat(delayed.getSupplyErrors().get(SupplyRule.LAST).getMissingScu()).isEqualTo(20);
  }

  @Test
  void lateQuoteOutsideTheWindowLeavesAnUnmatchedPlan() throws IOException {
    compare(buy(0, 10), buy(60, 10), buy(120, 20), buy(191, 5));
    MarketScore score = score(TradeSide.PURCHASE);
    assertThat(score.getMatched()).isEqualTo(2);
    assertThat(score.getSupplyErrors()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({"30,0,20,200", "90,5,80,600"})
  void differentHorizonsMatchDifferentOutcomesForTheSamePlan(
      int eta, int tolerance, int coveredScu, int adverseCents) throws IOException {
    var settings =
        new MarketComparison.Settings(
            Duration.ofMinutes(eta), Duration.ofMinutes(tolerance), SETTINGS.holdScu());
    compare(
        settings,
        buy(0, 100),
        buy(5, 100),
        buy(10, 100),
        buy(40, 20).put("price_buy", 102),
        buy(105, 80).put("price_buy", 106));
    MarketScore score = score(TradeSide.PURCHASE);
    assertThat(score.getMatched()).isOne();
    assertThat(score.getSupplyErrors().get(SupplyRule.LAST).getCoveredScu()).isEqualTo(coveredScu);
    assertThat(score.getPriceErrors().get(PriceRule.LAST).getAdverseCents())
        .isEqualTo(adverseCents);
  }

  @Test
  void overlappingWindowsExposeHowManyDistinctLaterQuotesWereUsed() throws IOException {
    compare(buy(0, 10), buy(5, 20), buy(65, 30));
    assertThat(score(TradeSide.PURCHASE).getMatched()).isEqualTo(2);
    assertThat(score(TradeSide.PURCHASE).getDistinctReports()).isEqualTo(1);
  }

  @Test
  void splitsSeriesAtEveryCutoverEvenIfThePatchNameReturns() throws IOException {
    compare(
        buy(0, 10),
        buy(60, 10),
        buy(120, 10),
        buy(180, 20).put("live_since", at(170)),
        buy(240, 20).put("live_since", at(170)),
        buy(300, 30).put("material_id", SECOND),
        buy(360, 40).put("terminal_id", SECOND));
    assertThat(groups).hasSize(4);
    assertThat(groups).extracting(r -> r.score().getMatched()).containsExactly(2L, 1L, 0L, 0L);
    assertThat(groups).allSatisfy(r -> assertThat(r.score().getSupplyErrors()).isEmpty());
  }

  @Test
  void countsMissingTimesAndConflictingVersionsWithoutUsingThem() throws IOException {
    var summary =
        compare(
            buy(0, 10).putNull("live_version"),
            buy(10, 20).putNull("live_since"),
            buy(20, 40).putNull("reported_at"),
            buy(30, 40).put("game_version", "different"),
            buy(40, 25).put("live_since", at(60)),
            buy(50, 10).put("reported_at", at(70)));
    assertThat(summary).isEqualTo(new MarketComparison.Summary(6, 6, 0));
    assertThat(groups).isEmpty();
  }

  @Test
  void aSameTimeRevisionDoesNotProvideAnotherTrainingSample() throws IOException {
    var counts =
        compare(buy(0, 20), buy(10, 30).put("reported_at", at(0)), buy(60, 40), buy(120, 50));
    assertThat(counts.revisions()).isOne();
    MarketScore score = score(TradeSide.PURCHASE);
    assertThat(score.getSparseSupply()).isEqualTo(2);
    assertThat(score.getSupplyErrors()).isEmpty();
  }

  @Test
  void sameNameAndChangedVersionStartSeparateSamples() throws IOException {
    compare(buy(0, 10), buy(60, 20).put("live_version", "next"), buy(120, 30));
    assertThat(groups).hasSize(3);
    assertThat(groups).allSatisfy(r -> assertThat(r.score().getMatched()).isZero());
  }

  @Test
  void agesTheWindowAtReceiptAndRejectsFutureColumnsOutsideTheProjection() throws IOException {
    int day = 24 * 60;
    compare(buy(0, 10), buy(60, 10), buy(16 * day, 80), buy(16 * day + 60, 60));
    assertThat(score(TradeSide.PURCHASE).getSparseSupply()).isEqualTo(4);
    assertThatThrownBy(() -> compare(buy(0, 10).put("scu_sell_stock", 400)))
        .isInstanceOf(tools.jackson.core.JacksonException.class);
  }

  @Test
  void rejectsUnorderedOrDuplicateInput() {
    assertThatThrownBy(() -> compare(buy(20, 30), buy(10, 20)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("line 2");
    assertThatThrownBy(() -> compare(buy(10, 30), buy(10, 20)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("line 2");
  }

  @ParameterizedTest
  @CsvSource({
    "9223372036854775807,0",
    "60,9223372036854775807",
    "153722867280912930,0",
    "600000000000000,0",
    "60,600000000000000",
    "300000000000000,300000000000000"
  })
  void rejectsUnrepresentableWindowsEvenWithoutAFollowingReport(
      String eta, String tolerance, @TempDir Path directory) throws IOException {
    Path export = Files.writeString(directory.resolve("quote.jsonl"), buy(0, 100).toString());
    String[] args = {export.toString(), eta, tolerance, "256"};
    assertThatThrownBy(() -> MarketComparison.main(args))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("ETA or tolerance");
  }

  @ParameterizedTest
  @CsvSource({"0,0,1", "1,-1,1", "2,1,0", "1,0,200001"})
  void rejectsInvalidHorizonsAndHold(int eta, int tolerance, int hold) {
    assertThatThrownBy(() ->
            new MarketComparison.Settings(
                Duration.ofMinutes(eta), Duration.ofMinutes(tolerance), hold))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private MarketScore score(TradeSide side) {
    return groups.stream().filter(r -> r.side() == side).findFirst().orElseThrow().score();
  }

  private MarketComparison.Summary compare(ObjectNode... rows) throws IOException {
    return compare(SETTINGS, rows);
  }

  private MarketComparison.Summary compare(MarketComparison.Settings settings, ObjectNode... rows)
      throws IOException {
    String lines = Arrays.stream(rows).map(ObjectNode::toString).collect(Collectors.joining("\n"));
    try (var reader = new BufferedReader(new StringReader(lines))) {
      return MarketComparison.compare(reader, settings, groups::add);
    }
  }

  private static String at(long minute) {
    return START.plus(Duration.ofMinutes(minute)).toString();
  }

  private static ObjectNode both(long minute, long units, long buy, long sell) {
    return buy(minute, units)
        .put("price_buy", buy)
        .put("price_sell", sell)
        .put("inventory_grade_sell", 1)
        .put("scu_sell", 0);
  }

  private static ObjectNode buy(long minute, long units) {
    return JsonMapper.shared()
        .createObjectNode()
        .put("terminal_id", "10000000-0000-0000-0000-000000000001")
        .put("material_id", "20000000-0000-0000-0000-000000000002")
        .put("observation_id", minute + 1)
        .put("first_seen_at", at(minute))
        .put("reported_at", at(minute))
        .put("live_version", "test")
        .put("live_since", at(-1))
        .putNull("game_version")
        .put("price_buy", 100)
        .putNull("price_buy_avg")
        .put("scu_buy", units)
        .put("inventory_grade_buy", 4)
        .putNull("price_sell")
        .putNull("price_sell_avg")
        .putNull("scu_sell")
        .putNull("inventory_grade_sell");
  }
}
