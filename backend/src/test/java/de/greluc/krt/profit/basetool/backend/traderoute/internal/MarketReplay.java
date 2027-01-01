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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** One price series, read in order of receipt, with a bounded distinct-report window. */
@RequiredArgsConstructor
final class MarketReplay {
  /** Time to trade, matching tolerance and hold size shared by this series. */
  private final MarketComparison.Settings settings;

  /** First eligible observation identifying the market and LIVE version of this series. */
  private final MarketObservation first;

  private final NavigableMap<Instant, MarketObservation> history = new TreeMap<>();
  private final ArrayDeque<Plan> outstanding = new ArrayDeque<>();
  private final Map<Band, MarketScore> scores = new LinkedHashMap<>();

  /** Whether this is a new report rather than a correction or a backdated observation. */
  boolean accept(@NotNull MarketObservation row) {
    Instant report = Objects.requireNonNull(row.reportedAt());
    boolean fresh = history.isEmpty() || report.isAfter(history.lastKey());
    history.put(report, row);
    if (history.size() > MarketForecast.WINDOW) {
      history.pollFirstEntry();
    }
    if (!fresh) {
      return false;
    }

    match(row, report);
    var recent =
        history.values().stream().filter(entry -> !entry.expiredAt(row.firstSeenAt())).toList();
    for (RouteOffer offer : row.offers()) {
      if (row.price(offer.side()) == null) {
        continue;
      }
      var band = new Band(offer.side(), Age.of(Duration.between(report, row.firstSeenAt())));
      MarketScore score = scores.computeIfAbsent(band, _ -> new MarketScore());
      MarketForecast forecast = MarketForecast.at(offer, recent, settings.holdScu());
      score.plan(forecast, row);
      schedule(row.firstSeenAt(), score, forecast);
    }
    return true;
  }

  private void schedule(
      @NotNull Instant receipt, @NotNull MarketScore score, @NotNull MarketForecast forecast) {
    try {
      Instant eta = receipt.plus(settings.eta());
      outstanding.addLast(new Plan(eta, eta.plus(settings.tolerance()), score, forecast));
    } catch (ArithmeticException | DateTimeException overflow) {
      throw new IllegalArgumentException("ETA or tolerance exceeds the timestamp range", overflow);
    }
  }

  private void match(@NotNull MarketObservation row, @NotNull Instant report) {
    while (!outstanding.isEmpty() && !report.isBefore(outstanding.getFirst().eta())) {
      Plan plan = outstanding.removeFirst();
      if (!report.isAfter(plan.until())) {
        plan.score().measure(plan.forecast(), row, settings.holdScu());
      }
    }
  }

  void finish(@NotNull Consumer<Result> sink) {
    scores.forEach((band, score) ->
        sink.accept(
            new Result(
                first.terminalId(),
                first.materialId(),
                first.liveVersion(),
                first.liveSince(),
                band.side(),
                band.age(),
                settings,
                score)));
  }

  /** Delay between the source's report and the planner receiving it. */
  enum Age {
    UP_TO_1H,
    UP_TO_6H,
    UP_TO_24H,
    UP_TO_7D,
    OVER_7D;

    @NotNull
    static Age of(@NotNull Duration delay) {
      if (delay.compareTo(Duration.ofHours(1)) <= 0) {
        return UP_TO_1H;
      }
      if (delay.compareTo(Duration.ofHours(6)) <= 0) {
        return UP_TO_6H;
      }
      if (delay.compareTo(Duration.ofDays(1)) <= 0) {
        return UP_TO_24H;
      }
      return delay.compareTo(Duration.ofDays(7)) <= 0 ? UP_TO_7D : OVER_7D;
    }
  }

  /** A stratum within one series. */
  private record Band(TradeSide side, Age age) {}

  /** One frozen decision awaiting its first eligible report. */
  private record Plan(Instant eta, Instant until, MarketScore score, MarketForecast forecast) {}

  /** Public market dimensions and additive scores of one comparison group. */
  record Result(
      UUID terminalId,
      UUID materialId,
      String liveVersion,
      Instant liveSince,
      TradeSide side,
      Age reportAge,
      MarketComparison.Settings settings,
      MarketScore score) {}
}
