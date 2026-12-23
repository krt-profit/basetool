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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The gauges of the live UEX cities and space stations without a storage place, read fresh on every
 * sample (REQ-P4K-086, REQ-OBS-022): {@code basetool_catalogue_uex_places_unconfirmed{state}}
 * counts them, {@code basetool_catalogue_uex_place_unconfirmed_oldest_age_seconds} is the age of
 * the oldest. The alert {@code StoragePlaceUnconfirmed} fires past 7 days.
 */
@Component
@RequiredArgsConstructor
public class UnconfirmedUexPlaceGauges implements BusinessGaugeSource {

  private final UnconfirmedUexPlaces places;
  private final Clock clock;

  private final AtomicLong proposed = new AtomicLong();
  private final AtomicLong waiting = new AtomicLong();
  private final AtomicLong oldestAgeSeconds = new AtomicLong();

  @Override
  public void register(@NotNull MeterRegistry registry) {
    registerCount(registry, CatalogueMetricNames.UEX_PLACE_PROPOSED, proposed);
    registerCount(registry, CatalogueMetricNames.UEX_PLACE_WAITING, waiting);
    Gauge.builder(
            CatalogueMetricNames.CATALOGUE_UEX_PLACE_UNCONFIRMED_OLDEST_AGE,
            oldestAgeSeconds,
            AtomicLong::doubleValue)
        .baseUnit("seconds")
        .register(registry);
  }

  @Override
  public void sample() {
    UnconfirmedUexPlaces.Unconfirmed current = places.current();
    proposed.set(current.proposed());
    waiting.set(current.waiting());
    oldestAgeSeconds.set(
        current
            .oldestSince()
            .map(since -> Math.max(0L, Duration.between(since, clock.instant()).toSeconds()))
            .orElse(0L));
  }

  /**
   * Registers the count of one state.
   *
   * @param registry the registry
   * @param state the state
   * @param count its count
   */
  private static void registerCount(
      @NotNull MeterRegistry registry, @NotNull String state, @NotNull AtomicLong count) {
    Gauge.builder(
            CatalogueMetricNames.CATALOGUE_UEX_PLACES_UNCONFIRMED, count, AtomicLong::doubleValue)
        .tag(CatalogueMetricNames.TAG_STATE, state)
        .register(registry);
  }
}
