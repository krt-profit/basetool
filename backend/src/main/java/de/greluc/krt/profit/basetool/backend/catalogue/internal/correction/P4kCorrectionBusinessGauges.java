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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The gauge {@code basetool_p4k_corrections_live{source}}: the live corrections of P4K values per
 * {@link P4kCorrectionSource} (REQ-OBS-022, REQ-P4K-091).
 */
@Component
@RequiredArgsConstructor
public class P4kCorrectionBusinessGauges implements BusinessGaugeSource {

  private final P4kCorrectionRepository repository;

  private final Map<P4kCorrectionSource, AtomicLong> live =
      new EnumMap<>(P4kCorrectionSource.class);

  @Override
  public void register(@NotNull MeterRegistry registry) {
    for (P4kCorrectionSource source : P4kCorrectionSource.values()) {
      AtomicLong holder = live.computeIfAbsent(source, _ -> new AtomicLong());
      Gauge.builder(CatalogueMetricNames.P4K_CORRECTIONS_LIVE, holder, AtomicLong::doubleValue)
          .tag(CatalogueMetricNames.TAG_SOURCE, source.name())
          .register(registry);
    }
  }

  @Override
  public void sample() {
    live.forEach((source, holder) -> holder.set(repository.countBySourceAndLiftedAtIsNull(source)));
  }
}
