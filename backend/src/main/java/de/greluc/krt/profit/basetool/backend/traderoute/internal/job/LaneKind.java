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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobLength;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobRefusal;
import java.time.Duration;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** The three lanes route jobs run in (REQ-TRADE-042). */
@RequiredArgsConstructor
enum LaneKind {
  /** Searches over few stops. */
  SHORT_SEARCH(
      RouteJobRefusal.SEARCH_LANE_FULL,
      TradeRouteProblemCode.TRADE_ROUTE_SEARCH_BUSY,
      "error.traderoute.jobs.searchBusy",
      Duration.ofSeconds(10)),
  /** Searches over many stops. */
  LONG_SEARCH(
      RouteJobRefusal.LONG_SLOT_FULL,
      TradeRouteProblemCode.TRADE_ROUTE_LONG_SLOT_FULL,
      "error.traderoute.jobs.longSlotFull",
      Duration.ofSeconds(30)),
  /** The edit steps, which neither count as a search nor end one. */
  FAST(
      RouteJobRefusal.FAST_LANE_FULL,
      TradeRouteProblemCode.TRADE_ROUTE_FAST_LANE_BUSY,
      "error.traderoute.jobs.fastLaneBusy",
      Duration.ofSeconds(2));

  /** What a full lane counts as. */
  private final @Getter RouteJobRefusal whenFull;

  private final TradeRouteProblemCode refusal;
  private final String messageKey;
  private final Duration retryAfter;

  /**
   * Finds the lane of a job.
   *
   * @param kind what it computes
   * @param stops the most stops it searches
   * @return the lane
   */
  @NotNull
  static LaneKind of(@NotNull RouteJobKind kind, int stops) {
    if (!kind.isSearch()) {
      return FAST;
    }
    return switch (RouteJobLength.of(stops)) {
      case SHORT -> SHORT_SEARCH;
      case LONG -> LONG_SEARCH;
    };
  }

  /**
   * Creates the refusal of a job the lane has no room for.
   *
   * @return the refusal
   */
  @NotNull
  TradeRouteProblemException refuse() {
    return TradeRouteProblemException.retryLater(refusal, messageKey, retryAfter);
  }
}
