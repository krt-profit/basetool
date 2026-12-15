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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The scmdb gauges (REQ-OBS-022, REQ-P4K-097, REQ-P4K-099): when the set was last read completely,
 * since when the applied set is not the build's, the applied set's entries per section and the
 * disabled addresses. A timestamp is 0 while it has no value.
 */
@Component
@RequiredArgsConstructor
public class ScmdbBusinessGauges implements BusinessGaugeSource {

  private final ScmdbStateRepository stateRepository;
  private final ScmdbDisableRepository disableRepository;

  private final AtomicLong lastSuccess = new AtomicLong();
  private final AtomicLong mismatchSince = new AtomicLong();
  private final AtomicLong disabled = new AtomicLong();
  private final Map<ScmdbSection, AtomicLong> entries = new EnumMap<>(ScmdbSection.class);

  @Override
  public void register(@NotNull MeterRegistry registry) {
    Gauge.builder(CatalogueMetricNames.P4K_SCMDB_LAST_SUCCESS, lastSuccess, AtomicLong::doubleValue)
        .register(registry);
    Gauge.builder(
            CatalogueMetricNames.P4K_SCMDB_MISMATCH_SINCE, mismatchSince, AtomicLong::doubleValue)
        .register(registry);
    Gauge.builder(CatalogueMetricNames.P4K_SCMDB_DISABLED, disabled, AtomicLong::doubleValue)
        .register(registry);
    for (ScmdbSection section : ScmdbSection.values()) {
      AtomicLong holder = entries.computeIfAbsent(section, _ -> new AtomicLong());
      Gauge.builder(CatalogueMetricNames.P4K_SCMDB_ENTRIES, holder, AtomicLong::doubleValue)
          .tag(CatalogueMetricNames.TAG_SECTION, section.tag())
          .register(registry);
    }
  }

  @Override
  public void sample() {
    ScmdbState state = stateRepository.findByChannel(ScmdbState.LIVE).orElse(null);
    lastSuccess.set(seconds(state == null ? null : state.getLastSuccessAt()));
    mismatchSince.set(seconds(state == null ? null : state.getMismatchSince()));
    entries.forEach((section, holder) -> holder.set(state == null ? 0 : state.count(section)));
    disabled.set(disableRepository.count());
  }

  /**
   * Converts a time to epoch seconds.
   *
   * @param time the time, or {@code null}
   * @return its epoch seconds, 0 for none
   */
  private static long seconds(@Nullable Instant time) {
    return time == null ? 0 : time.getEpochSecond();
  }
}
