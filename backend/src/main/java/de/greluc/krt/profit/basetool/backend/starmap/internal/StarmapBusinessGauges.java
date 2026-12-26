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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Counts the objects of the starmap by kind (REQ-MAP-036, REQ-OBS-029). */
@Component
@RequiredArgsConstructor
public class StarmapBusinessGauges implements BusinessGaugeSource {

  /** How long the counts hold, since building the whole starmap costs more than one count. */
  static final Duration RECOUNT_AFTER = Duration.ofMinutes(15);

  private final StarmapService starmap;
  private final Clock clock;

  /** When the counts were last read. */
  @NotNull private Instant countedAt = Instant.EPOCH;

  private final Map<MapObjectKind, AtomicLong> counts =
      Collections.unmodifiableMap(
          Arrays.stream(MapObjectKind.values())
              .collect(
                  Collectors.toMap(
                      Function.identity(),
                      _ -> new AtomicLong(),
                      (first, _) -> first,
                      () -> new EnumMap<>(MapObjectKind.class))));

  @Override
  public void register(@NotNull MeterRegistry registry) {
    counts.forEach((kind, count) ->
        Gauge.builder(StarmapMetricNames.OBJECTS, count, AtomicLong::doubleValue)
            .tag(MetricNames.TAG_KIND, kind.name())
            .register(registry));
  }

  /** Counts the objects of every star system once {@link #RECOUNT_AFTER} has passed. */
  @Override
  public void sample() {
    Instant now = clock.instant();
    if (now.isBefore(countedAt.plus(RECOUNT_AFTER))) {
      return;
    }
    Map<MapObjectKind, Long> found =
        starmap.read().systems().stream()
            .flatMap(system -> system.counts().stream())
            .collect(
                Collectors.groupingBy(
                    StarmapKindCountDto::kind, Collectors.summingLong(StarmapKindCountDto::count)));
    counts.forEach((kind, count) -> count.set(found.getOrDefault(kind, 0L)));
    countedAt = now;
  }
}
