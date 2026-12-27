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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange.Side;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange.State;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRanges;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Joins UEX's range of the last month with the kept price reports (REQ-TRADE-199). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredTradePriceRanges implements TradePriceRanges {

  /** How many equal reports it takes to call a price unmoved. */
  private static final int REPORTS_OF_AN_UNMOVED_PRICE = 3;

  private final TradePriceReportRepository rows;
  private final TradePriceReports reports;
  private final ExternalSyncRunRepository runs;

  @NotNull
  @Unmodifiable
  @Override
  public List<TradePriceRange> at(
      @NotNull Set<UUID> terminalIds, @Nullable Instant patchLiveSince) {
    if (terminalIds.isEmpty()) {
      return List.of();
    }
    LiveVersion live = liveVersion();
    return rows
        .findRanges(terminalIds, countingSince(patchLiveSince), live.name(), live.seenAt())
        .stream()
        .map(row -> range(row, live))
        .toList();
  }

  @NotNull
  private Instant countingSince(@Nullable Instant patchLiveSince) {
    Instant oldest = reports.oldestKept();
    return patchLiveSince == null || patchLiveSince.isBefore(oldest) ? oldest : patchLiveSince;
  }

  @NotNull
  private LiveVersion liveVersion() {
    return runs.findFirstBySourceSystemAndAggregateAndGameVersionIsNotNullOrderByStartedAtDesc(
            SyncSourceSystem.UEX, SyncAggregate.COMMODITY_PRICE_RANGE)
        .map(ExternalSyncRun::getGameVersion)
        .flatMap(version ->
            runs.findFirstBySourceSystemAndAggregateAndGameVersionOrderByStartedAt(
                SyncSourceSystem.UEX, SyncAggregate.COMMODITY_PRICE_RANGE, version))
        .map(first -> new LiveVersion(first.getGameVersion(), first.getStartedAt()))
        .orElse(LiveVersion.UNKNOWN);
  }

  @NotNull
  private static TradePriceRange range(@NotNull TradePriceRangeRow row, @NotNull LiveVersion live) {
    boolean reportedInLive =
        row.getGameVersion() != null && row.getGameVersion().equals(live.name());
    return new TradePriceRange(
        row.getTerminalId(),
        row.getCommodityId(),
        side(
            reportedInLive ? row.getUexBuyLow() : null,
            reportedInLive ? row.getUexBuyHigh() : null,
            row.getOwnBuyLow(),
            row.getOwnBuyHigh(),
            row.getOwnBuyReports()),
        side(
            reportedInLive ? row.getUexSellLow() : null,
            reportedInLive ? row.getUexSellHigh() : null,
            row.getOwnSellLow(),
            row.getOwnSellHigh(),
            row.getOwnSellReports()),
        !reportedInLive && live.outdates(row.getGameVersion(), row.getReportedAt()));
  }

  @NotNull
  private static Side side(
      @Nullable BigDecimal uexLow,
      @Nullable BigDecimal uexHigh,
      @Nullable BigDecimal ownLow,
      @Nullable BigDecimal ownHigh,
      long ownReports) {
    BigDecimal low = uexLow == null || ownLow == null ? either(uexLow, ownLow) : uexLow.min(ownLow);
    BigDecimal high =
        uexHigh == null || ownHigh == null ? either(uexHigh, ownHigh) : uexHigh.max(ownHigh);
    if (low == null || high == null) {
      return Side.UNKNOWN;
    }
    if (low.compareTo(high) < 0) {
      return new Side(State.MOVED, low, high);
    }
    return ownReports >= REPORTS_OF_AN_UNMOVED_PRICE
        ? new Side(State.UNMOVED, low, high)
        : Side.UNKNOWN;
  }

  @Nullable
  private static BigDecimal either(@Nullable BigDecimal one, @Nullable BigDecimal other) {
    return one == null ? other : one;
  }

  /**
   * The live game version as the range runs know it.
   *
   * @param name the version, or {@code null} before the first run
   * @param seenAt when a run first saw it, or {@code null} before the first run
   */
  private record LiveVersion(@Nullable String name, @Nullable Instant seenAt) {

    private static final LiveVersion UNKNOWN = new LiveVersion(null, null);

    /** Whether a last report is from an earlier version and no newer one came since. */
    private boolean outdates(@Nullable String version, @Nullable Instant reportedAt) {
      return seenAt != null && version != null && reportedAt != null && reportedAt.isBefore(seenAt);
    }
  }
}
