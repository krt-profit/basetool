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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.TradeRouteMetricNames;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Counts the reports about stops by scale and outcome, every series from zero on (REQ-TRADE-117).
 */
@Component
public class StopReportMetrics {

  private final Map<Series, Counter> reports = new HashMap<>();

  /**
   * Registers the counters.
   *
   * @param registry the registry
   */
  public StopReportMetrics(@NotNull MeterRegistry registry) {
    for (RatingScale scale : RatingScale.values()) {
      for (StopReportOutcome outcome : StopReportOutcome.values()) {
        reports.put(
            new Series(scale, outcome),
            Counter.builder(TradeRouteMetricNames.STOP_REPORTS)
                .description("Reports about stops by scale and outcome (REQ-TRADE-117)")
                .tag(TradeRouteMetricNames.TAG_SCALE, scale.name().toLowerCase(Locale.ROOT))
                .tag(MetricNames.TAG_OUTCOME, outcome.getLabel())
                .register(registry));
      }
    }
  }

  /**
   * Counts one report.
   *
   * @param scale its scale
   * @param outcome what came of it
   */
  void count(@NotNull RatingScale scale, @NotNull StopReportOutcome outcome) {
    Objects.requireNonNull(reports.get(new Series(scale, outcome))).increment();
  }

  private record Series(@NotNull RatingScale scale, @NotNull StopReportOutcome outcome) {}
}
