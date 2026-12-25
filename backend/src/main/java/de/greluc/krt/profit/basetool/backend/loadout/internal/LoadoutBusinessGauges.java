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
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGauges;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Samples how many loadouts members keep and in which state, and how long a status recheck waits
 * (REQ-OBS-030).
 */
@Component
@RequiredArgsConstructor
public class LoadoutBusinessGauges implements BusinessGaugeSource {

  private final LoadoutRepository loadouts;
  private final ActiveLoadoutRepository activeLoadouts;
  private final LoadoutConditionCounts conditionCounts;
  private final LoadoutStatusRecheckRepository rechecks;
  private final AtomicLong oldestRecheckAge = new AtomicLong();
  private final AtomicLong total = new AtomicLong();
  private final AtomicLong active = new AtomicLong();
  private final AtomicLong stale = new AtomicLong();
  private final AtomicLong dormant = new AtomicLong();

  @Override
  public void register(@NotNull MeterRegistry registry) {
    registerState(registry, LoadoutMetricNames.STATE_TOTAL, total);
    registerState(registry, LoadoutMetricNames.STATE_ACTIVE, active);
    registerState(registry, LoadoutMetricNames.STATE_STALE, stale);
    registerState(registry, LoadoutMetricNames.STATE_DORMANT, dormant);
    BusinessGauges.ageGauge(
        registry, LoadoutMetricNames.STATUS_RECHECK_OLDEST_AGE, oldestRecheckAge);
  }

  @Override
  public void sample() {
    total.set(loadouts.count());
    active.set(activeLoadouts.countByLoadoutIdNotNull());
    LoadoutConditionCounts.Counts counts = conditionCounts.current();
    stale.set(counts.stale());
    dormant.set(counts.dormant());
    oldestRecheckAge.set(BusinessGauges.ageSeconds(rechecks.findOldestNotedAt().orElse(null)));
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
