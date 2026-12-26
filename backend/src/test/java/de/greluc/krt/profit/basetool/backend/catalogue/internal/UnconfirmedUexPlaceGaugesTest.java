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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The gauges of the UEX places without a storage place: one count per state and the age of the
 * longest waiting one, 0 while there is none (REQ-P4K-086, REQ-OBS-022).
 */
class UnconfirmedUexPlaceGaugesTest {

  private static final Instant NOW = Instant.parse("2026-01-10T00:00:00Z");

  private final UnconfirmedUexPlaces places = mock(UnconfirmedUexPlaces.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final UnconfirmedUexPlaceGauges gauges =
      new UnconfirmedUexPlaceGauges(places, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void theCountsAndTheAge_areReadOnEverySample_andFallToZero() {
    when(places.current())
        .thenReturn(
            new UnconfirmedUexPlaces.Unconfirmed(3, 2, Optional.of(NOW.minus(Duration.ofDays(8)))),
            new UnconfirmedUexPlaces.Unconfirmed(0, 0, Optional.empty()));
    gauges.register(registry);
    assertThat(age()).isZero();

    gauges.sample();

    assertThat(count("proposed")).isEqualTo(3.0);
    assertThat(count("waiting")).isEqualTo(2.0);
    assertThat(age()).isEqualTo(Duration.ofDays(8).toSeconds());

    gauges.sample();

    assertThat(count("proposed")).isZero();
    assertThat(count("waiting")).isZero();
    assertThat(age()).isZero();
  }

  private double count(String state) {
    return registry
        .get(CatalogueMetricNames.CATALOGUE_UEX_PLACES_UNCONFIRMED)
        .tag(CatalogueMetricNames.TAG_STATE, state)
        .gauge()
        .value();
  }

  private double age() {
    return registry
        .get(CatalogueMetricNames.CATALOGUE_UEX_PLACE_UNCONFIRMED_OLDEST_AGE)
        .gauge()
        .value();
  }
}
