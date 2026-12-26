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

package de.greluc.krt.profit.basetool.backend.starmap.internal.measure;

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapMetricNames;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Counts and times the measurements (REQ-MAP-007); every series starts at zero. */
@Component
class MeasurementMetrics {

  /** Where the buckets start: about half the median of a calculation without its database reads. */
  private static final Duration SHORTEST = Duration.ofNanos(50_000);

  /** Where the buckets end; a measurement that waits for a new geometry takes seconds. */
  private static final Duration LONGEST = Duration.ofSeconds(10);

  private final Map<MeasurementOutcome, Counter> measurements;
  private final Timer duration;

  /**
   * Registers the meters.
   *
   * @param meterRegistry the registry
   */
  MeasurementMetrics(@NotNull MeterRegistry meterRegistry) {
    this.measurements =
        Arrays.stream(MeasurementOutcome.values())
            .collect(
                Collectors.toUnmodifiableMap(
                    Function.identity(),
                    outcome ->
                        Counter.builder(StarmapMetricNames.MEASUREMENTS)
                            .description("Measurements on the starmap by outcome (REQ-MAP-007)")
                            .tag(MetricNames.TAG_OUTCOME, outcome.label())
                            .register(meterRegistry)));
    this.duration =
        Timer.builder(StarmapMetricNames.MEASUREMENT_DURATION)
            .description("Duration of a measurement on the starmap (REQ-MAP-007)")
            .publishPercentileHistogram()
            .minimumExpectedValue(SHORTEST)
            .maximumExpectedValue(LONGEST)
            .register(meterRegistry);
  }

  /**
   * Records one measurement.
   *
   * @param outcome how it ended
   * @param nanos how long it took, in nanoseconds
   */
  void record(@NotNull MeasurementOutcome outcome, long nanos) {
    Objects.requireNonNull(measurements.get(outcome), "every outcome is registered").increment();
    duration.record(Duration.ofNanos(nanos));
  }
}
