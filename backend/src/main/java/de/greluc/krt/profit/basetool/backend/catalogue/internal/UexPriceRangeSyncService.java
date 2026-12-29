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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityPriceRangeDto;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Stores UEX's price ranges of the last month in {@code material_price} (REQ-TRADE-198).
 *
 * <p>Only rows that already carry a price are filled; prices and their report times stay. A failed
 * or empty call leaves the ranges of its terminals as they are and the run incomplete.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UexPriceRangeSyncService {

  private final UexClient uexClient;
  private final LiveGameVersionCheck liveVersion;
  private final SyncRunProgress progress;
  private final SyncChunkWriter chunkWriter;
  private final MaterialRepository materials;
  private final MaterialRedirectRepository redirects;
  private final TerminalRepository terminals;
  private final MaterialPriceRepository prices;
  private final TradePriceReports priceReports;
  private final UexCallPause pause;
  private final PriceRangeGauges gauges;

  /**
   * Deletes the expired price reports, then reads the live game version and the ranges of every
   * priced terminal and stores them. Belongs into a recorded attempt, which keeps the live version
   * whether or not every terminal can be read.
   *
   * @return the number of price rows whose range was stored
   */
  public int syncPriceRanges() {
    priceReports.deleteExpired();
    if (liveVersion.check() == null) {
      log.warn("UEX named no live game version; the stored price ranges stay.");
      progress.invalidateCensus();
      return 0;
    }
    UexMergedListings listings = chunkWriter.inNewTransaction(this::loadListings);
    List<Integer> terminalIds = prices.findPricedTerminalUexIds();
    int stored = 0;
    for (int from = 0; from < terminalIds.size(); from += UexClient.MAX_TERMINALS_PER_CALL) {
      if (from > 0) {
        pause.betweenCalls();
      }
      int to = Math.min(terminalIds.size(), from + UexClient.MAX_TERMINALS_PER_CALL);
      List<Integer> asked = terminalIds.subList(from, to);
      UexClient.FetchResult<UexCommodityPriceRangeDto> answer =
          uexClient.getCommodityPriceRanges(asked);
      if (!answer.complete() || answer.data().isEmpty()) {
        log.warn("Incomplete UEX price ranges for terminals {}. Keeping the stored ranges.", asked);
        progress.invalidateCensus();
      } else {
        stored += store(answer.data(), listings);
      }
    }
    gauges.refresh();
    log.info("Stored the price ranges of {} commodity price row(s).", stored);
    return stored;
  }

  @NotNull
  private UexMergedListings loadListings() {
    return UexMergedListings.of(
        materials.findUexCommodityRefs(),
        redirects.findMergedUexCommodityRefs(),
        terminals.findUexTerminalRefs(),
        prices.findPriceKeyRefs());
  }

  private int store(
      @NotNull List<UexCommodityPriceRangeDto> ranges, @NotNull UexMergedListings listings) {
    return chunkWriter
        .write(
            listings.withoutListedTwinPrices(
                ranges,
                UexCommodityPriceRangeDto::idCommodity,
                UexCommodityPriceRangeDto::idTerminal),
            SyncChunkWriter.DEFAULT_CHUNK_SIZE,
            chunk -> writeChunk(chunk, listings.lookups()),
            "commodity price range",
            range ->
                "(idCommodity=" + range.idCommodity() + ", idTerminal=" + range.idTerminal() + ")")
        .results()
        .size();
  }

  @NotNull
  private List<UUID> writeChunk(
      @NotNull List<UexCommodityPriceRangeDto> chunk, @NotNull UexMatrixLookups lookups) {
    Map<UUID, UexCommodityPriceRangeDto> byRow = new HashMap<>();
    for (UexCommodityPriceRangeDto range : chunk) {
      UUID materialId = lookups.parentId(range.idCommodity());
      UUID terminalId = lookups.terminalId(range.idTerminal());
      UUID rowId =
          materialId == null || terminalId == null ? null : lookups.rowId(materialId, terminalId);
      if (rowId != null) {
        byRow.put(rowId, range);
      }
    }
    List<MaterialPrice> rows = prices.findAllById(byRow.keySet());
    for (MaterialPrice row : rows) {
      UexCommodityPriceRangeDto range = byRow.get(row.getId());
      if (range != null) {
        fill(row, range);
      }
    }
    return rows.stream().map(MaterialPrice::getId).toList();
  }

  private static void fill(@NotNull MaterialPrice row, @NotNull UexCommodityPriceRangeDto range) {
    fillSide(range.buyLow(), range.buyHigh(), row::setRangeBuyLow, row::setRangeBuyHigh);
    fillSide(range.sellLow(), range.sellHigh(), row::setRangeSellLow, row::setRangeSellHigh);
    String version = UexValues.parseGameVersion(range.gameVersion());
    if (!Objects.equals(row.getGameVersion(), version) || row.getGameVersionSince() == null) {
      row.setGameVersion(version);
      row.setGameVersionSince(version == null ? null : range.reportedAt());
    }
  }

  private static void fillSide(
      @Nullable BigDecimal low,
      @Nullable BigDecimal high,
      @NotNull Consumer<BigDecimal> lowest,
      @NotNull Consumer<BigDecimal> highest) {
    boolean known = low != null && high != null && low.signum() > 0 && low.compareTo(high) <= 0;
    lowest.accept(known ? low : null);
    highest.accept(known ? high : null);
  }
}
