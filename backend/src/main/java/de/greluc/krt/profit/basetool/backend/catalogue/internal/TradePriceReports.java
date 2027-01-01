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

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Keeps public market observations, price reports and members' daily price ranges for 30 days. */
@Component
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class TradePriceReports {

  /** How long a report is kept and may count. */
  private static final Duration KEPT = Duration.ofDays(30);

  private final TradePriceReportRepository reports;
  private final Clock clock;

  /**
   * Keeps each new price report and each change to the market state of a locked price chunk.
   *
   * @param priceIds the ids of the rows
   * @param live live version evidence used to price this chunk
   */
  @Transactional
  public void keepLastReportsOf(@NotNull Collection<UUID> priceIds, @NotNull LiveGameVersion live) {
    if (!priceIds.isEmpty()) {
      Instant received = clock.instant();
      Instant since = received.minus(KEPT);
      reports.keepLastReports(priceIds, since);
      reports.keepMarketChanges(priceIds, received, since, live.name(), live.seenAt());
    }
  }

  /**
   * Expires reports by report time, observations by receipt time and member prices by UTC day.
   *
   * @return the total number of rows removed
   */
  @Transactional
  public int deleteExpired() {
    Instant oldest = oldestKept();
    return reports.deleteReportedBefore(oldest)
        + reports.deleteReceivedBefore(oldest)
        + reports.deleteMemberDaysUpTo(LocalDate.ofInstant(oldest, ZoneOffset.UTC));
  }

  /**
   * Returns the time from which on reports are kept.
   *
   * @return 30 days ago
   */
  @NotNull
  public Instant oldestKept() {
    return clock.instant().minus(KEPT);
  }
}
