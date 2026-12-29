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
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Samples how long the oldest status recheck waits (REQ-OBS-030, REQ-LXCH-003). */
@Component
@RequiredArgsConstructor
public class LoadoutStatusRecheckGauge implements BusinessGaugeSource {

  private final LoadoutStatusRecheckRepository rechecks;
  private final AtomicLong oldestAge = new AtomicLong();

  @Override
  public void register(@NotNull MeterRegistry registry) {
    BusinessGauges.ageGauge(registry, LoadoutMetricNames.STATUS_RECHECK_OLDEST_AGE, oldestAge);
  }

  @Override
  public void sample() {
    oldestAge.set(BusinessGauges.ageSeconds(rechecks.findOldestNotedAt().orElse(null)));
  }
}
