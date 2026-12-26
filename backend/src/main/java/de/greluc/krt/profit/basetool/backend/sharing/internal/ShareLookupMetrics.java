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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Counts the lookups of share codes by outcome, every outcome from zero on (REQ-OBS-030). */
@Component
class ShareLookupMetrics {

  private final Map<ShareLookupOutcome, Counter> counters = new EnumMap<>(ShareLookupOutcome.class);

  /**
   * Registers one counter per outcome.
   *
   * @param registry the registry to register with
   */
  ShareLookupMetrics(@NotNull MeterRegistry registry) {
    for (ShareLookupOutcome outcome : ShareLookupOutcome.values()) {
      counters.put(
          outcome,
          Counter.builder(SharingMetricNames.LOOKUPS)
              .description("Lookups of share codes by outcome")
              .tag(SharingMetricNames.TAG_OUTCOME, outcome.label())
              .register(registry));
    }
  }

  /**
   * Counts one lookup.
   *
   * @param outcome what came of it
   */
  void count(@NotNull ShareLookupOutcome outcome) {
    Objects.requireNonNull(counters.get(outcome)).increment();
  }
}
