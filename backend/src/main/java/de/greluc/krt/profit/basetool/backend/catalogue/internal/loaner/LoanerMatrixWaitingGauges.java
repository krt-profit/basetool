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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The gauges of a waiting loaner matrix revision (REQ-HANGAR-033, REQ-OBS-011), read fresh on every
 * sample: {@code basetool_loaner_matrix_revision_waiting_age_seconds{reason}}, how long the waiting
 * revision has waited since it was first read, on the series of its reason and 0 on the other, and
 * {@code basetool_loaner_matrix_open_texts}, how many of its texts are open. Both read 0 while no
 * revision waits. The alert {@code LoanerMatrixRevisionWaiting} fires past 7 days.
 */
@Component
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class LoanerMatrixWaitingGauges implements BusinessGaugeSource {

  private final LoanerMatrixStates states;
  private final Clock clock;

  private final Map<LoanerWaitingReason, AtomicLong> ages =
      new EnumMap<>(LoanerWaitingReason.class);
  private final AtomicLong openTexts = new AtomicLong();

  /**
   * Creates the gauges on the system clock.
   *
   * @param states reads the waiting revision
   */
  @Autowired
  public LoanerMatrixWaitingGauges(@NotNull LoanerMatrixStates states) {
    this(states, Clock.systemUTC());
  }

  @Override
  public void register(@NotNull MeterRegistry registry) {
    for (LoanerWaitingReason reason : LoanerWaitingReason.values()) {
      AtomicLong age = ages.computeIfAbsent(reason, _ -> new AtomicLong());
      Gauge.builder(
              CatalogueMetricNames.LOANER_MATRIX_REVISION_WAITING_AGE, age, AtomicLong::doubleValue)
          .baseUnit("seconds")
          .tag(MetricNames.TAG_REASON, reason.name().toLowerCase(Locale.ROOT))
          .register(registry);
    }
    Gauge.builder(CatalogueMetricNames.LOANER_MATRIX_OPEN_TEXTS, openTexts, AtomicLong::doubleValue)
        .register(registry);
  }

  @Override
  public void sample() {
    LoanerMatrixWaitingDto waiting = states.current().waiting();
    for (LoanerWaitingReason reason : LoanerWaitingReason.values()) {
      long age =
          waiting == null || waiting.reason() != reason
              ? 0L
              : Math.max(
                  0L,
                  Duration.between(waiting.revision().firstReadAt(), clock.instant()).toSeconds());
      ages.computeIfAbsent(reason, _ -> new AtomicLong()).set(age);
    }
    openTexts.set(waiting == null ? 0L : waiting.openTexts());
  }
}
