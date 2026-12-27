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
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapOffer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapOfferReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeSide;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialSalePrices;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePrice;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityPriceDto;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.testcontext.LeafServiceMockTest;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * UEX's average of an older game version counts for no reader of the prices (REQ-DATA-030). A run
 * commits on its own, so its rows are removed again after the test.
 */
@LeafServiceMockTest
class OutdatedAverageIntegrationTest {

  private static final int MINE = 993_101;
  private static final int CITY = 993_102;
  private static final int ORE = 993_103;
  private static final String OLD_VERSION = "4.10.3";
  private static final String LIVE_VERSION = "5.0.0";
  private static final BigDecimal BUY = new BigDecimal("100");
  private static final BigDecimal BUY_AVERAGE = new BigDecimal("90.25");
  private static final BigDecimal SELL = new BigDecimal("190");
  private static final BigDecimal SELL_AVERAGE = new BigDecimal("180.5");

  @Autowired private ApplicationContext context;
  @Autowired private UexClient uexClient;
  @Autowired private UexCommodityPriceSyncService prices;
  @Autowired private SyncRunService runs;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TradeCatalogueReader routes;
  @Autowired private ProfitCalculationService calculator;
  @Autowired private MaterialSalePrices salePrices;
  @Autowired private MaterialPriceOverviewService overview;
  @Autowired private MapOfferReader map;

  @RegisterExtension private final CommittedRows committed = new CommittedRows();
  @RegisterExtension private final RecordedPriceRuns recorded = new RecordedPriceRuns();

  private CommittedTradeMarket market;
  private UUID hauler;

  @BeforeEach
  void setUp() {
    market = new CommittedTradeMarket(context, committed);
    hauler = CommittedTradeMarket.hauler(context, committed, 96);
    jdbc.update("UPDATE terminal SET id_terminal = ? WHERE id = ?", MINE, market.a);
    jdbc.update("UPDATE terminal SET id_terminal = ? WHERE id = ?", CITY, market.c);
    jdbc.update("UPDATE material SET id_commodity = ? WHERE id = ?", ORE, market.ore);
    jdbc.update(
        "UPDATE material_price SET game_version = ? WHERE material_id = ?",
        OLD_VERSION,
        market.ore);
  }

  @Test
  @DisplayName("every reader counts with the average until the patch and then with the last price")
  void everyReaderDropsTheAverageOfAnOlderVersion() {
    Instant reported = recorded.startedAt().minusSeconds(3_600);

    run(OLD_VERSION, reported);
    assertEveryReaderCountsWith(BUY_AVERAGE, SELL_AVERAGE);

    run(LIVE_VERSION, reported);
    assertEveryReaderCountsWith(BUY, SELL);

    run(LIVE_VERSION, Instant.now().plusSeconds(1));
    assertEveryReaderCountsWith(BUY_AVERAGE, SELL_AVERAGE);
  }

  private void assertEveryReaderCountsWith(BigDecimal buy, BigDecimal sell) {
    assertThat(routes.offers())
        .filteredOn(offer -> offer.commodityId().equals(market.ore))
        .anySatisfy(offer -> assertPrice(offer.purchasePrice(), buy, BUY))
        .anySatisfy(offer -> assertPrice(offer.salePrice(), sell, SELL));
    assertThat(calculator.calculateProfit(hauler, null, null))
        .filteredOn(row -> row.materialId().equals(market.ore))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.minBuyPrice()).isEqualByComparingTo(buy);
          assertThat(row.maxSellPrice()).isEqualByComparingTo(sell);
          assertThat(row.profitPerScu()).isEqualByComparingTo(sell.subtract(buy));
        });
    assertThat(
            Objects.requireNonNull(salePrices.quotes(List.of(market.ore)).get(market.ore))
                .highest()
                .pricePerScu())
        .isEqualByComparingTo(sell);
    assertThat(
            overview.getMaterialPriceOverview(
                "Trade exchange commodity " + market.ore, PageRequest.of(0, 10)))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.minPriceBuy()).isEqualByComparingTo(buy);
          assertThat(row.maxPriceSell()).isEqualByComparingTo(sell);
        });
    assertThat(map.commodity(market.ore, MapTradeSide.BUY).orElseThrow().offers())
        .singleElement()
        .extracting(MapOffer::price)
        .satisfies(price -> assertThat(price).isEqualByComparingTo(buy));
  }

  private static void assertPrice(TradePrice price, BigDecimal expected, BigDecimal last) {
    assertThat(price).isNotNull();
    assertThat(price.expected()).isEqualByComparingTo(expected);
    assertThat(price.last()).isEqualByComparingTo(last);
  }

  private void run(String version, Instant reportedAt) {
    when(uexClient.getLiveGameVersion()).thenReturn(version);
    when(uexClient.getCommoditiesPricesAll())
        .thenReturn(
            UexClient.FetchResult.partial(
                List.of(
                    listed(MINE, reportedAt).priceBuy(BUY).priceBuyAvg(BUY_AVERAGE).build(),
                    listed(CITY, reportedAt).priceSell(SELL).priceSellAvg(SELL_AVERAGE).build())));

    assertThat(
            runs.run(
                    SyncSourceSystem.UEX,
                    SyncAggregate.COMMODITY_PRICE,
                    null,
                    prices::syncCommodityPrices)
                .count())
        .isEqualTo(2);
  }

  private static UexCommodityPriceDto.UexCommodityPriceDtoBuilder listed(
      int terminal, Instant reportedAt) {
    return UexCommodityPriceDto.builder()
        .idCommodity(ORE)
        .idTerminal(terminal)
        .scuBuy(500L)
        .scuSell(500L)
        .dateModified(reportedAt.getEpochSecond());
  }
}
