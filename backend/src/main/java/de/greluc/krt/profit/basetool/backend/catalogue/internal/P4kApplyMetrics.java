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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Times every P4K APPLY in {@code basetool_p4k_apply_duration_seconds{outcome}} and counts the
 * settlements of what an APPLY left for after its commit in {@code
 * basetool_p4k_loaner_settlements_total{source,outcome}} (REQ-OBS-022, REQ-HANGAR-036). Every
 * series is registered at zero at start, so the first failure is an increase the alert {@code
 * P4kLoanerSettlementMissed} sees.
 */
@Component
public class P4kApplyMetrics {

  private final Timer applySucceeded;
  private final Timer applyFailed;
  private final Counter applySettled;
  private final Counter applySettlementFailed;
  private final Counter repairSettled;
  private final Counter repairSettlementFailed;

  /**
   * Registers both APPLY outcomes and the four settlement series at zero.
   *
   * @param meterRegistry the registry
   */
  public P4kApplyMetrics(@NotNull MeterRegistry meterRegistry) {
    applySucceeded = applyTimer(meterRegistry, MetricNames.OUTCOME_SUCCEEDED);
    applyFailed = applyTimer(meterRegistry, MetricNames.OUTCOME_FAILED);
    applySettled =
        settlements(
            meterRegistry, CatalogueMetricNames.SETTLED_BY_APPLY, MetricNames.OUTCOME_SUCCEEDED);
    applySettlementFailed =
        settlements(
            meterRegistry, CatalogueMetricNames.SETTLED_BY_APPLY, MetricNames.OUTCOME_FAILED);
    repairSettled =
        settlements(
            meterRegistry, CatalogueMetricNames.SETTLED_BY_REPAIR, MetricNames.OUTCOME_SUCCEEDED);
    repairSettlementFailed =
        settlements(
            meterRegistry, CatalogueMetricNames.SETTLED_BY_REPAIR, MetricNames.OUTCOME_FAILED);
  }

  /**
   * Records one APPLY's transaction.
   *
   * @param nanos how long it ran, in nanoseconds
   * @param succeeded whether it committed
   */
  public void recordApply(long nanos, boolean succeeded) {
    (succeeded ? applySucceeded : applyFailed).record(nanos, TimeUnit.NANOSECONDS);
  }

  /**
   * Counts one settlement.
   *
   * @param source who settled
   * @param succeeded whether the settlement committed
   */
  void countSettlement(@NotNull SettledBy source, boolean succeeded) {
    Counter counter =
        switch (source) {
          case APPLY -> succeeded ? applySettled : applySettlementFailed;
          case REPAIR -> succeeded ? repairSettled : repairSettlementFailed;
        };
    counter.increment();
  }

  /**
   * Builds one outcome series of the APPLY timer.
   *
   * @param meterRegistry the registry
   * @param outcome the outcome label
   * @return the timer
   */
  private static @NotNull Timer applyTimer(
      @NotNull MeterRegistry meterRegistry, @NotNull String outcome) {
    return Timer.builder(CatalogueMetricNames.P4K_APPLY_DURATION)
        .description("Duration of a P4K APPLY's transaction (REQ-OBS-022)")
        .tag(MetricNames.TAG_OUTCOME, outcome)
        .register(meterRegistry);
  }

  /**
   * Builds one settlement series.
   *
   * @param meterRegistry the registry
   * @param source the settlement's source label
   * @param outcome the outcome label
   * @return the counter
   */
  private static @NotNull Counter settlements(
      @NotNull MeterRegistry meterRegistry, @NotNull String source, @NotNull String outcome) {
    return Counter.builder(CatalogueMetricNames.P4K_LOANER_SETTLEMENTS)
        .description(
            "Settlements of the concept marks and loaners a P4K APPLY left (REQ-HANGAR-036)")
        .tag(CatalogueMetricNames.TAG_SOURCE, source)
        .tag(MetricNames.TAG_OUTCOME, outcome)
        .register(meterRegistry);
  }
}
