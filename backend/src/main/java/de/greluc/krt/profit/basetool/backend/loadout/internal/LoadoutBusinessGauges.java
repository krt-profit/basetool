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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Samples how many loadouts members keep and how many are active, and the reports about them
 * (REQ-OBS-030).
 */
@Component
@RequiredArgsConstructor
public class LoadoutBusinessGauges implements BusinessGaugeSource {

  private final LoadoutRepository loadouts;
  private final ActiveLoadoutRepository activeLoadouts;
  private final LoadoutConditionCounts conditionCounts;
  private final ShareCodes shareCodes;
  private final LoadoutShareReportRepository shareReports;
  private final LoadoutValueReportRepository valueReports;
  private final DisputedValueRepository disputedValues;
  private final LoadoutCalculator calculator;
  private final Clock clock;
  private final AtomicLong total = new AtomicLong();
  private final AtomicLong active = new AtomicLong();
  private final AtomicLong shared = new AtomicLong();
  private final AtomicLong stale = new AtomicLong();
  private final AtomicLong dormant = new AtomicLong();
  private final AtomicLong openShareReports = new AtomicLong();
  private final AtomicLong closedShareReports = new AtomicLong();
  private final AtomicLong openValueReports = new AtomicLong();
  private final AtomicLong closedValueReports = new AtomicLong();
  private final AtomicLong disputed = new AtomicLong();
  private final AtomicLong oldestOpenReport = new AtomicLong();

  @Override
  public void register(@NotNull MeterRegistry registry) {
    registerState(registry, LoadoutMetricNames.STATE_TOTAL, total);
    registerState(registry, LoadoutMetricNames.STATE_ACTIVE, active);
    registerState(registry, LoadoutMetricNames.STATE_SHARED, shared);
    registerState(registry, LoadoutMetricNames.STATE_STALE, stale);
    registerState(registry, LoadoutMetricNames.STATE_DORMANT, dormant);
    registerReports(registry, LoadoutReportKind.SHARE, LoadoutMetricNames.OPEN, openShareReports);
    registerReports(
        registry, LoadoutReportKind.SHARE, LoadoutMetricNames.CLOSED, closedShareReports);
    registerReports(registry, LoadoutReportKind.VALUE, LoadoutMetricNames.OPEN, openValueReports);
    registerReports(
        registry, LoadoutReportKind.VALUE, LoadoutMetricNames.CLOSED, closedValueReports);
    Gauge.builder(LoadoutMetricNames.DISPUTED_VALUES, disputed, AtomicLong::doubleValue)
        .register(registry);
    Gauge.builder(LoadoutMetricNames.OLDEST_REPORT, oldestOpenReport, AtomicLong::doubleValue)
        .baseUnit(MetricNames.UNIT_SECONDS)
        .register(registry);
  }

  @Override
  public void sample() {
    total.set(loadouts.count());
    active.set(activeLoadouts.countByLoadoutIdNotNull());
    shared.set(shareCodes.count(ShareKind.LOADOUT));
    LoadoutConditionCounts.Counts counts = conditionCounts.current();
    stale.set(counts.stale());
    dormant.set(counts.dormant());
    openShareReports.set(shareReports.countByClosedAtIsNull());
    closedShareReports.set(shareReports.countByClosedAtIsNotNull());
    openValueReports.set(valueReports.countByClosedAtIsNull());
    closedValueReports.set(valueReports.countByClosedAtIsNotNull());
    String build = calculator.build();
    disputed.set(
        build == null
            ? 0
            : disputedValues.countByBuildVersionAndFormulaVersion(
                build, LoadoutCalculator.FORMULA_VERSION));
    oldestOpenReport.set(
        Stream.of(shareReports.findOldestOpen(), valueReports.findOldestOpen())
            .flatMap(Optional::stream)
            .min(Comparator.naturalOrder())
            .map(oldest -> Duration.between(oldest, clock.instant()).toSeconds())
            .orElse(0L));
  }

  /**
   * Registers the gauge of the reports of one kind in one state.
   *
   * @param registry the registry to register with
   * @param kind what the reports are about
   * @param state the state label
   * @param holder the holder the sample writes the count into
   */
  private static void registerReports(
      @NotNull MeterRegistry registry,
      @NotNull LoadoutReportKind kind,
      @NotNull String state,
      @NotNull AtomicLong holder) {
    Gauge.builder(LoadoutMetricNames.REPORTS, holder, AtomicLong::doubleValue)
        .tag(LoadoutMetricNames.TAG_KIND, kind.getLabel())
        .tag(LoadoutMetricNames.TAG_STATE, state)
        .register(registry);
  }

  /**
   * Registers the gauge of one state.
   *
   * @param registry the registry to register with
   * @param state the state label
   * @param holder the holder the sample writes the count into
   */
  private static void registerState(
      @NotNull MeterRegistry registry, @NotNull String state, @NotNull AtomicLong holder) {
    Gauge.builder(LoadoutMetricNames.LOADOUTS, holder, AtomicLong::doubleValue)
        .tag(LoadoutMetricNames.TAG_STATE, state)
        .register(registry);
  }
}
