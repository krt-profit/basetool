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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityPriceDto;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.testcontext.LeafServiceMockTest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTool;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A price run whose feed names a terminal and a commodity the catalogue lacks is a successful one
 * and moves the time of the prices (REQ-TRADE-002, REQ-TRADE-008), and the job stores prices while
 * the route tool is off (REQ-TRADE-169). A run commits on its own, so its rows are removed again
 * after the test.
 */
@LeafServiceMockTest
class UexCommodityPriceRunIntegrationTest {

  private static final int KNOWN_TERMINAL = 993_001;
  private static final int UNKNOWN_TERMINAL = 993_002;
  private static final int KNOWN_COMMODITY = 993_003;
  private static final int UNKNOWN_COMMODITY = 993_004;
  private static final String OLD_VERSION = "4.10.3";
  private static final String LIVE_VERSION = "5.0.0";

  @Autowired private UexClient uexClient;
  @Autowired private UexCommodityPriceSyncService prices;
  @Autowired private LiveGameVersions liveVersions;
  @Autowired private TradeCatalogueReader reader;
  @Autowired private TerminalRepository terminals;
  @Autowired private MaterialRepository materials;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TradeRouteTool routeTool;
  @Autowired private AutowireCapableBeanFactory beans;

  @RegisterExtension private final CommittedRows committed = new CommittedRows();
  @RegisterExtension private final RecordedPriceRuns recorded = new RecordedPriceRuns();

  private final String newCommodityName = "Price-Run-Unknown-" + UUID.randomUUID();

  @BeforeEach
  void setUp() {
    Terminal terminal = new Terminal();
    terminal.setIdTerminal(KNOWN_TERMINAL);
    terminal.setName("Price-Run-Terminal");
    committed.terminal(terminals.save(terminal).getId());
    Material material = new Material();
    material.setIdCommodity(KNOWN_COMMODITY);
    material.setName("Price-Run-Known");
    material.setType(MaterialType.NO_REFINE);
    committed.material(materials.save(material).getId());
  }

  @AfterEach
  void recordImportedMaterial() {
    materials.findByName(newCommodityName).ifPresent(row -> committed.material(row.getId()));
  }

  @Test
  @DisplayName("an unknown terminal and an unknown commodity keep a price run complete")
  void unknownRowsKeepTheRunComplete() {
    when(uexClient.getCommoditiesPricesAll())
        .thenReturn(
            UexClient.FetchResult.of(
                List.of(
                    price(KNOWN_COMMODITY, "Price-Run-Known", KNOWN_TERMINAL),
                    price(KNOWN_COMMODITY, "Price-Run-Known", UNKNOWN_TERMINAL),
                    price(UNKNOWN_COMMODITY, newCommodityName, KNOWN_TERMINAL))));

    SyncRunService.Result first = run();
    final Instant firstTime = reader.pricesSyncedAt();
    SyncRunService.Result second = run();

    assertThat(List.of(first.status(), second.status()))
        .allMatch(status -> status == SyncRunStatus.SUCCESS || status == SyncRunStatus.UNCHANGED);
    assertThat(first.count()).isEqualTo(2);
    assertThat(firstTime).isAfterOrEqualTo(recorded.startedAt());
    assertThat(reader.pricesSyncedAt()).isAfter(firstTime);
  }

  @Test
  @DisplayName("a run keeps each report of a row once")
  void aRunKeepsEachReportOnce() {
    Instant reported = Instant.now().minusSeconds(7_200).truncatedTo(ChronoUnit.SECONDS);
    for (Instant at : List.of(reported, reported, reported.plusSeconds(60))) {
      when(uexClient.getCommoditiesPricesAll())
          .thenReturn(
              UexClient.FetchResult.of(
                  List.of(price(KNOWN_COMMODITY, "Price-Run-Known", KNOWN_TERMINAL, at))));
      run();
    }

    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM trade_price_report r"
                    + " JOIN material_price p ON p.id = r.material_price_id"
                    + " JOIN terminal t ON t.id = p.terminal_id WHERE t.id_terminal = ?",
                Integer.class,
                KNOWN_TERMINAL))
        .isEqualTo(2);
    assertThat(observedCommodities()).containsExactly(KNOWN_COMMODITY, KNOWN_COMMODITY);
  }

  @Test
  @DisplayName("a failed price chunk keeps the valid observation exactly once on replay")
  void onlyTheInvalidTimestampFailsOnReplay() {
    Instant reported = Instant.now().minusSeconds(1_800).truncatedTo(ChronoUnit.SECONDS);
    when(uexClient.getCommoditiesPricesAll())
        .thenReturn(
            UexClient.FetchResult.of(
                List.of(
                    price(KNOWN_COMMODITY, "Price-Run-Known", KNOWN_TERMINAL, reported),
                    price(
                        UNKNOWN_COMMODITY,
                        newCommodityName,
                        KNOWN_TERMINAL,
                        Instant.parse("+400000-01-01T00:00:00Z")))));

    SyncRunService.Result replay = run();

    assertThat(replay.complete()).isFalse();
    assertThat(replay.count()).isOne();
    assertThat(observedCommodities()).containsExactly(KNOWN_COMMODITY);
  }

  private List<Integer> observedCommodities() {
    return jdbc.queryForList(
        """
        SELECT m.id_commodity FROM trade_market_observation o
          JOIN terminal t ON t.id = o.terminal_id
          JOIN material m ON m.id = o.material_id
         WHERE t.id_terminal = ? ORDER BY o.observation_id
        """,
        Integer.class,
        KNOWN_TERMINAL);
  }

  @Test
  @DisplayName("only an accepted quote contributes an observation during a partial price run")
  void partialMatrixKeepsOnlyAcceptedPublicData() {
    Instant reported = Instant.now().minusSeconds(1_800).truncatedTo(ChronoUnit.SECONDS);
    UexCommodityPriceDto listing =
        UexCommodityPriceDto.builder()
            .idCommodity(KNOWN_COMMODITY)
            .idTerminal(KNOWN_TERMINAL)
            .priceBuy(BigDecimal.TEN)
            .priceBuyAvg(BigDecimal.ONE)
            .scuBuy(4_000_000_000L)
            .scuSell(0L)
            .scuSellStock(20L)
            .statusBuy(4)
            .statusSell(1)
            .containerSizes("8,16")
            .dateModified(reported.getEpochSecond())
            .build();
    when(uexClient.getCommoditiesPricesAll())
        .thenReturn(
            UexClient.FetchResult.partial(
                List.of(listing, price(KNOWN_COMMODITY, "Price-Run-Known", UNKNOWN_TERMINAL))));

    assertThat(run().complete()).isFalse();
    assertThat(run().complete()).isFalse();

    assertThat(
            jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM trade_market_observation o
                  JOIN terminal t ON t.id = o.terminal_id
                 WHERE t.id_terminal = ? AND o.price_buy = 10 AND o.scu_buy = 4000000000
                   AND o.scu_sell = 0 AND o.scu_sell_stock = 20 AND o.price_sell IS NULL
                   AND o.inventory_grade_buy = 4 AND o.inventory_grade_sell = 1
                   AND o.container_sizes = ARRAY[8,16] AND o.reported_at < o.first_seen_at
                """,
                Integer.class,
                KNOWN_TERMINAL))
        .isOne();
  }

  @Test
  @DisplayName("a price run names a new live version, before the next range run")
  void aPriceRunNamesANewLiveVersion() {
    listsTheKnownPrice();
    when(uexClient.getLiveGameVersion()).thenReturn(OLD_VERSION);
    run();
    when(uexClient.getLiveGameVersion()).thenReturn(LIVE_VERSION);

    run();

    LiveGameVersion live = liveVersions.current();
    assertThat(live.name()).isEqualTo(LIVE_VERSION);
    assertThat(live.outdates(OLD_VERSION, recorded.startedAt())).isTrue();
    assertThat(
            jdbc.queryForList(
                """
                SELECT o.live_version FROM trade_market_observation o
                  JOIN terminal t ON t.id = o.terminal_id
                 WHERE t.id_terminal = ? AND o.live_since IS NOT NULL
                 ORDER BY o.observation_id
                """,
                String.class,
                KNOWN_TERMINAL))
        .containsExactly(OLD_VERSION, LIVE_VERSION);
  }

  @Test
  @DisplayName("without the live version a run stores the prices and the last known one stays")
  void aFailedVersionReadKeepsThePricesAndTheKnownVersion() {
    listsTheKnownPrice();
    when(uexClient.getLiveGameVersion()).thenReturn(LIVE_VERSION);
    run();
    when(uexClient.getLiveGameVersion()).thenReturn(null);

    SyncRunService.Result withoutVersion = run();

    assertThat(withoutVersion.complete()).isTrue();
    assertThat(withoutVersion.count()).isOne();
    assertThat(liveVersions.current().name()).isEqualTo(LIVE_VERSION);
  }

  @Test
  @DisplayName("the price job stores prices while the route tool is switched off")
  void thePriceJobStoresPricesWhileTheRouteToolIsOff() {
    assertThat(routeTool.isEnabled()).isFalse();
    listsTheKnownPrice();
    when(uexClient.getLiveGameVersion())
        .thenAnswer(_ -> {
          recorded.recordActive();
          return LIVE_VERSION;
        });

    scheduledJob().syncPrices();

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM material_price WHERE price_buy > 0 AND terminal_id IN"
                    + " (SELECT id FROM terminal WHERE id_terminal = ?)",
                Integer.class,
                KNOWN_TERMINAL))
        .isOne();
  }

  private void listsTheKnownPrice() {
    when(uexClient.getCommoditiesPricesAll())
        .thenReturn(
            UexClient.FetchResult.of(
                List.of(price(KNOWN_COMMODITY, "Price-Run-Known", KNOWN_TERMINAL))));
  }

  /** Builds the job, which no test context schedules, from the beans of the application. */
  private UexCommodityPriceScheduler scheduledJob() {
    return (UexCommodityPriceScheduler)
        beans.autowire(
            UexCommodityPriceScheduler.class,
            AutowireCapableBeanFactory.AUTOWIRE_CONSTRUCTOR,
            false);
  }

  private SyncRunService.Result run() {
    return recorded.run(SyncAggregate.COMMODITY_PRICE, prices::syncCommodityPrices);
  }

  private static UexCommodityPriceDto price(int commodity, String name, int terminal) {
    return price(commodity, name, terminal, null);
  }

  private static UexCommodityPriceDto price(
      int commodity, String name, int terminal, @Nullable Instant reportedAt) {
    return UexCommodityPriceDto.builder()
        .dateModified(reportedAt == null ? null : reportedAt.getEpochSecond())
        .idCommodity(commodity)
        .commodityName(name)
        .idTerminal(terminal)
        .priceBuy(BigDecimal.TEN)
        .build();
  }
}
