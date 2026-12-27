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

import de.greluc.krt.profit.basetool.backend.kernel.AppException;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Times every calculation of a loadout, each outcome from zero on (REQ-OBS-030). */
@Component
class LoadoutCalculationMetrics {

  /** The histogram's buckets; 300 ms is the target of REQ-LCALC-007. */
  private static final Duration[] BUCKETS = {
    Duration.ofMillis(50),
    Duration.ofMillis(100),
    Duration.ofMillis(200),
    Duration.ofMillis(300),
    Duration.ofMillis(500),
    Duration.ofSeconds(1),
    Duration.ofSeconds(3)
  };

  private final Map<LoadoutCalculationOutcome, Timer> timers =
      new EnumMap<>(LoadoutCalculationOutcome.class);

  /**
   * Registers one histogram per outcome.
   *
   * @param registry the registry to register with
   */
  LoadoutCalculationMetrics(@NotNull MeterRegistry registry) {
    for (LoadoutCalculationOutcome outcome : LoadoutCalculationOutcome.values()) {
      timers.put(
          outcome,
          Timer.builder(LoadoutMetricNames.CALCULATION)
              .description("Duration of a loadout calculation by outcome")
              .tag(MetricNames.TAG_OUTCOME, outcome.label())
              .serviceLevelObjectives(BUCKETS)
              .register(registry));
    }
  }

  /**
   * Runs and times one calculation.
   *
   * @param calculation the calculation
   * @param <T> what it returns
   * @return its result
   */
  @NotNull
  <T> T time(@NotNull Supplier<T> calculation) {
    long begun = System.nanoTime();
    LoadoutCalculationOutcome outcome = LoadoutCalculationOutcome.FAILED;
    try {
      T result = calculation.get();
      outcome = LoadoutCalculationOutcome.SUCCEEDED;
      return result;
    } catch (AppException refusal) {
      outcome = LoadoutCalculationOutcome.REFUSED;
      throw refusal;
    } finally {
      Objects.requireNonNull(timers.get(outcome))
          .record(System.nanoTime() - begun, TimeUnit.NANOSECONDS);
    }
  }
}
