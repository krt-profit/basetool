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
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityPriceRangeDto;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.testcontext.LeafServiceMockTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
  private static final int MERGED_COMMODITY = 993_104;
  private static final int OTHER_TERMINAL = 993_105;
  private static final String OLD_VERSION = "4.10.3";
  private static final String LIVE_VERSION = "5.0.0";
  private static final Instant FIRST_REPORT = Instant.parse("2954-06-15T12:00:00Z");

  @Autowired private UexClient uexClient;
  @Autowired private UexPriceRangeSyncService ranges;
  @Autowired private SyncRunProgress progress;
  @Autowired private TerminalRepository terminals;
  @Autowired private MaterialRepository materials;
  @Autowired private MaterialPriceRepository prices;
  @Autowired private LiveGameVersions liveVersions;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension private final CommittedRows committed = new CommittedRows();
  @RegisterExtension private final RecordedPriceRuns recorded = new RecordedPriceRuns();

  private UUID priceId;
  private UUID materialId;

  @BeforeEach
  void setUp() {
    Material material = material(COMMODITY, "Price-Range-Known");
    materialId = material.getId();
    priceId = pricedTerminal(TERMINAL, material);
    material(UNPRICED_COMMODITY, "Price-Range-Unpriced");
    when(uexClient.getLiveGameVersion()).thenReturn(LIVE_VERSION);
  }

  @Test
  @DisplayName("a run stores the range of each side and names the live game version")
  void aRunStoresTheRangesAndTheLiveVersion() {
    UUID other = pricedTerminal(OTHER_TERMINAL, materials.findById(materialId).orElseThrow());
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
    assertThat(prices.findById(other).orElseThrow().getRangeBuyLow()).isNull();
    MaterialPrice stored = stored();
    assertThat(stored.getRangeBuyLow()).isEqualByComparingTo("9");
    assertThat(stored.getRangeBuyHigh()).isEqualByComparingTo("12");
    assertThat(stored.getRangeSellLow()).isNull();
    assertThat(stored.getRangeSellHigh()).isNull();
    assertThat(stored.getPriceBuy()).isEqualByComparingTo("10");
    assertThat(stored.getGameVersion()).isEqualTo(LIVE_VERSION);
    assertThat(liveVersions.current().name()).isEqualTo(LIVE_VERSION);
  }

  @Test
  @DisplayName("each side keeps its own range")
  void theTwoSidesKeepApart() {
    answer(
        row(COMMODITY, LIVE_VERSION, FIRST_REPORT)
            .buyLow(new BigDecimal("9"))
            .buyHigh(new BigDecimal("12"))
            .sellLow(new BigDecimal("14"))
            .sellHigh(new BigDecimal("20"))
            .build());

    run();

    MaterialPrice stored = stored();
    assertThat(stored.getRangeBuyLow()).isEqualByComparingTo("9");
    assertThat(stored.getRangeBuyHigh()).isEqualByComparingTo("12");
    assertThat(stored.getRangeSellLow()).isEqualByComparingTo("14");
    assertThat(stored.getRangeSellHigh()).isEqualByComparingTo("20");
  }

  @Test
  @DisplayName("the range of a merged listing yields to that of the material's own (REQ-DATA-046)")
  void theOwnListingWinsOverAMergedOne() {
    jdbc.update(
        "INSERT INTO material_redirect (id, canonical_id, retired_snapshot, uex_commodity_id)"
            + " VALUES (?, ?, '{}'::jsonb, ?)",
        UUID.randomUUID(),
        materialId,
        MERGED_COMMODITY);
    answer(
        row(COMMODITY, LIVE_VERSION, FIRST_REPORT)
            .buyLow(new BigDecimal("9"))
            .buyHigh(new BigDecimal("12"))
            .build(),
        row(MERGED_COMMODITY, LIVE_VERSION, FIRST_REPORT)
            .buyLow(new BigDecimal("900"))
            .buyHigh(new BigDecimal("1200"))
            .build());

    run();

    assertThat(stored().getRangeBuyLow()).isEqualByComparingTo("9");
    assertThat(stored().getRangeBuyHigh()).isEqualByComparingTo("12");
  }

  @Test
  @DisplayName("an empty answer keeps the stored ranges and leaves the run incomplete")
  void anEmptyAnswerLeavesTheRunIncomplete() {
    answer(
        row(COMMODITY, LIVE_VERSION, FIRST_REPORT)
            .buyLow(new BigDecimal("9"))
            .buyHigh(new BigDecimal("12"))
            .build());
    run();
    answer();

    assertThat(run().status()).isEqualTo(SyncRunStatus.PARTIAL);

    assertThat(stored().getRangeBuyLow()).isEqualByComparingTo("9");
  }

  @Test
  @DisplayName("the first report of a game version stays the start of the version's reports")
  void theFirstReportOfAVersionStaysItsStart() {
    answer(row(COMMODITY, OLD_VERSION, FIRST_REPORT).build());
    run();
    answer(row(COMMODITY, OLD_VERSION, FIRST_REPORT.plusSeconds(60)).build());
    run();
    assertThat(stored().getGameVersionSince()).isEqualTo(FIRST_REPORT);

    answer(row(COMMODITY, LIVE_VERSION, FIRST_REPORT).dateModified(null).build());
    run();
    assertThat(stored().getGameVersionSince()).isNull();

    Instant patched = FIRST_REPORT.plusSeconds(3_600);
    answer(row(COMMODITY, LIVE_VERSION, patched).build());
    run();

    assertThat(stored().getGameVersion()).isEqualTo(LIVE_VERSION);
    assertThat(stored().getGameVersionSince()).isEqualTo(patched);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  @DisplayName("a failed read keeps the stored ranges, but the new version is live at once")
  void aFailedReadKeepsTheStoredRanges(boolean hasData) {
    answer(
        row(COMMODITY, LIVE_VERSION, FIRST_REPORT)
            .buyLow(new BigDecimal("9"))
            .buyHigh(new BigDecimal("12"))
            .build());
    run();
    respond(() -> {
      List<UexCommodityPriceRangeDto> rows =
          hasData
              ? List.of(row(COMMODITY, "5.1.0", FIRST_REPORT.plusSeconds(60)).build())
              : List.of();
      progress.fetched(rows.size(), rows.size(), false);
      return UexClient.FetchResult.partial(rows);
    });
    when(uexClient.getLiveGameVersion()).thenReturn("5.1.0");

    assertThat(run().status()).isEqualTo(SyncRunStatus.PARTIAL);

    assertThat(stored().getRangeBuyLow()).isEqualByComparingTo("9");
    assertThat(stored().getGameVersion()).isEqualTo(LIVE_VERSION);
    assertThat(stored().getGameVersionSince()).isEqualTo(FIRST_REPORT);
    LiveGameVersion live = liveVersions.current();
    assertThat(live.name()).isEqualTo("5.1.0");
    assertThat(live.outdates(stored().getGameVersion(), recorded.startedAt().minusSeconds(1)))
        .isTrue();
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

  private @NotNull UUID pricedTerminal(int id, @NotNull Material material) {
    Terminal terminal = new Terminal();
    terminal.setIdTerminal(id);
    terminal.setName("Price-Range-Terminal-" + id);
    MaterialPrice price = new MaterialPrice();
    price.setTerminal(terminals.save(terminal));
    committed.terminal(terminal.getId());
    price.setMaterial(material);
    price.setPriceBuy(BigDecimal.TEN);
    price.setDateModified(FIRST_REPORT);
    return prices.save(price).getId();
  }

  private Material material(int commodity, @NotNull String name) {
    Material material = new Material();
    material.setIdCommodity(commodity);
    material.setName(name);
    material.setType(MaterialType.NO_REFINE);
    Material stored = materials.save(material);
    committed.material(stored.getId());
    return stored;
  }

  private void answer(UexCommodityPriceRangeDto... rows) {
    respond(() -> UexClient.FetchResult.of(List.of(rows)));
  }

  private void respond(@NotNull Supplier<UexClient.FetchResult<UexCommodityPriceRangeDto>> reply) {
    doAnswer(
            call -> {
              List<Integer> ids = call.getArgument(0);
              if (ids.contains(TERMINAL)) {
                return reply.get();
              }
              // Other batches need a complete answer without a matching price row.
              var unpriced =
                  row(UNPRICED_COMMODITY, LIVE_VERSION, FIRST_REPORT)
                      .idTerminal(ids.getFirst())
                      .build();
              return UexClient.FetchResult.of(List.of(unpriced));
            })
        .when(uexClient)
        .getCommodityPriceRanges(anyList());
  }

  private SyncRunService.Result run() {
    return recorded.run(SyncAggregate.COMMODITY_PRICE_RANGE, ranges::syncPriceRanges);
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
