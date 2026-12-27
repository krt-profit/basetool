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
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityPriceRangeDto;
import de.greluc.krt.profit.basetool.backend.testcontext.LeafServiceMockTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A range run stores what UEX tells about a price row, and only that (REQ-TRADE-198). The run
 * commits on its own, so its rows are removed again after the test.
 */
@LeafServiceMockTest
class UexPriceRangeRunIntegrationTest {

  private static final int TERMINAL = 993_101;
  private static final int COMMODITY = 993_102;
  private static final int UNPRICED_COMMODITY = 993_103;
  private static final String OLD_VERSION = "4.10.3";
  private static final String LIVE_VERSION = "5.0.0";
  private static final Instant FIRST_REPORT = Instant.parse("2954-06-15T12:00:00Z");

  @Autowired private UexClient uexClient;
  @Autowired private UexPriceRangeSyncService ranges;
  @Autowired private SyncRunService runs;
  @Autowired private SyncRunProgress progress;
  @Autowired private TerminalRepository terminals;
  @Autowired private MaterialRepository materials;
  @Autowired private MaterialPriceRepository prices;
  @Autowired private ExternalSyncRunRepository storedRuns;
  @Autowired private JdbcTemplate jdbc;

  private Instant startedAt;
  private UUID priceId;

  @BeforeEach
  void setUp() {
    startedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    Terminal terminal = new Terminal();
    terminal.setIdTerminal(TERMINAL);
    terminal.setName("Price-Range-Terminal");
    final MaterialPrice price = new MaterialPrice();
    price.setTerminal(terminals.save(terminal));
    price.setMaterial(material(COMMODITY, "Price-Range-Known"));
    price.setPriceBuy(BigDecimal.TEN);
    price.setDateModified(FIRST_REPORT);
    priceId = prices.save(price).getId();
    material(UNPRICED_COMMODITY, "Price-Range-Unpriced");
    when(uexClient.getLiveGameVersion()).thenReturn(LIVE_VERSION);
  }

  @AfterEach
  void tearDown() {
    jdbc.update("DELETE FROM material_price WHERE id = ?", priceId);
    jdbc.update("DELETE FROM material WHERE id_commodity IN (?, ?)", COMMODITY, UNPRICED_COMMODITY);
    jdbc.update("DELETE FROM terminal WHERE id_terminal = ?", TERMINAL);
    List<UUID> recorded =
        jdbc.queryForList(
            "SELECT id FROM external_sync_run"
                + " WHERE aggregate = 'COMMODITY_PRICE_RANGE' AND started_at >= ?::timestamptz",
            UUID.class,
            startedAt.toString());
    for (UUID run : recorded) {
      jdbc.update("DELETE FROM audit_event WHERE subject_id = ?", run);
      jdbc.update("DELETE FROM external_sync_run WHERE id = ?", run);
    }
  }

  @Test
  @DisplayName("a run stores the range of each side and names the live game version")
  void aRunStoresTheRangesAndTheLiveVersion() {
    answer(
        row(COMMODITY, LIVE_VERSION, FIRST_REPORT)
            .buyLow(new BigDecimal("9"))
            .buyHigh(new BigDecimal("12"))
            .sellLow(BigDecimal.ZERO)
            .sellHigh(BigDecimal.ZERO)
            .build(),
        row(UNPRICED_COMMODITY, LIVE_VERSION, FIRST_REPORT).build());

    SyncRunService.Result result = run();

    assertThat(result.status()).isEqualTo(SyncRunStatus.SUCCESS);
    assertThat(result.count()).isEqualTo(1);
    MaterialPrice stored = stored();
    assertThat(stored.getRangeBuyLow()).isEqualByComparingTo("9");
    assertThat(stored.getRangeBuyHigh()).isEqualByComparingTo("12");
    assertThat(stored.getRangeSellLow()).isNull();
    assertThat(stored.getRangeSellHigh()).isNull();
    assertThat(stored.getPriceBuy()).isEqualByComparingTo("10");
    assertThat(stored.getGameVersion()).isEqualTo(LIVE_VERSION);
    assertThat(
            storedRuns
                .findFirstBySourceSystemAndAggregateAndGameVersionIsNotNullOrderByStartedAtDesc(
                    SyncSourceSystem.UEX, SyncAggregate.COMMODITY_PRICE_RANGE))
        .get()
        .extracting(ExternalSyncRun::getGameVersion)
        .isEqualTo(LIVE_VERSION);
  }

  @Test
  @DisplayName("the first report of a game version stays the start of the version's reports")
  void theFirstReportOfAVersionStaysItsStart() {
    answer(row(COMMODITY, OLD_VERSION, FIRST_REPORT).build());
    run();
    answer(row(COMMODITY, OLD_VERSION, FIRST_REPORT.plusSeconds(60)).build());
    run();
    assertThat(stored().getGameVersionSince()).isEqualTo(FIRST_REPORT);

    Instant patched = FIRST_REPORT.plusSeconds(3_600);
    answer(row(COMMODITY, LIVE_VERSION, patched).build());
    run();

    assertThat(stored().getGameVersion()).isEqualTo(LIVE_VERSION);
    assertThat(stored().getGameVersionSince()).isEqualTo(patched);
  }

  @Test
  @DisplayName("a failed read keeps the stored ranges and leaves the run incomplete")
  void aFailedReadKeepsTheStoredRanges() {
    answer(
        row(COMMODITY, LIVE_VERSION, FIRST_REPORT)
            .buyLow(new BigDecimal("9"))
            .buyHigh(new BigDecimal("12"))
            .build());
    run();
    when(uexClient.getCommodityPriceRanges(List.of(TERMINAL)))
        .thenAnswer(_ -> {
          progress.fetched(0, 0, false);
          return UexClient.FetchResult.partial(List.of());
        });

    assertThat(run().status()).isEqualTo(SyncRunStatus.PARTIAL);

    assertThat(stored().getRangeBuyLow()).isEqualByComparingTo("9");
    assertThat(stored().getGameVersion()).isEqualTo(LIVE_VERSION);
  }

  @Test
  @DisplayName("a contradicting range is stored as none")
  void aContradictingRangeIsNone() {
    answer(
        row(COMMODITY, LIVE_VERSION, FIRST_REPORT)
            .buyLow(new BigDecimal("12"))
            .buyHigh(new BigDecimal("9"))
            .sellHigh(new BigDecimal("9"))
            .build());

    assertThat(run().status()).isEqualTo(SyncRunStatus.SUCCESS);

    assertThat(stored().getRangeBuyLow()).isNull();
    assertThat(stored().getRangeBuyHigh()).isNull();
    assertThat(stored().getRangeSellHigh()).isNull();
  }

  private Material material(int commodity, @NotNull String name) {
    Material material = new Material();
    material.setIdCommodity(commodity);
    material.setName(name);
    material.setType(MaterialType.NO_REFINE);
    return materials.save(material);
  }

  private void answer(UexCommodityPriceRangeDto... rows) {
    when(uexClient.getCommodityPriceRanges(List.of(TERMINAL)))
        .thenReturn(UexClient.FetchResult.of(List.of(rows)));
  }

  private SyncRunService.Result run() {
    return runs.run(
        SyncSourceSystem.UEX, SyncAggregate.COMMODITY_PRICE_RANGE, null, ranges::syncPriceRanges);
  }

  private MaterialPrice stored() {
    return prices.findById(priceId).orElseThrow();
  }

  private static UexCommodityPriceRangeDto.UexCommodityPriceRangeDtoBuilder row(
      int commodity, @NotNull String version, @NotNull Instant reportedAt) {
    return UexCommodityPriceRangeDto.builder()
        .idCommodity(commodity)
        .idTerminal(TERMINAL)
        .gameVersion(version)
        .dateModified(reportedAt.getEpochSecond());
  }
}
