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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.PriceRowAges;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What Prometheus reads of the switch, the route data's age and the price rows (REQ-TRADE-179). */
class TradeRouteGaugesTest {

  private static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");

  private final TradeRouteSwitch tool = mock(TradeRouteSwitch.class);
  private final RouteDataKeeper data = mock(RouteDataKeeper.class);
  private final TradeCatalogueReader catalogue = mock(TradeCatalogueReader.class);
  private final Clock clock = mock(Clock.class);
  private final PrometheusMeterRegistry registry =
      new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
  private final TradeRouteGauges gauges =
      new TradeRouteGauges(
          tool, data, catalogue, BoundProperties.defaults(TradePriceLimits.class), clock);

  @BeforeEach
  void setUp() {
    when(clock.instant()).thenReturn(NOW);
    gauges.register(registry);
  }

  @Test
  void registeringReadsNothingAndShowsTheSwitchAsOff() {
    assertThat(series("basetool_traderoute_enabled"))
        .containsExactly("basetool_traderoute_enabled 0.0");
    assertThat(series("basetool_traderoute_snapshot_age_seconds")).isEmpty();
    verifyNoInteractions(tool, data, catalogue);
  }

  @Test
  void theSwitchAndTheAgeOfTheDataShowWhileTheToolIsOn() {
    stored();
    when(tool.isEnabled()).thenReturn(true);

    gauges.sample();

    assertThat(series("basetool_traderoute_enabled"))
        .containsExactly("basetool_traderoute_enabled 1.0");
    assertThat(series("basetool_traderoute_snapshot_age_seconds"))
        .containsExactly("basetool_traderoute_snapshot_age_seconds 300.0");
  }

  @Test
  void theAgeGrowsWhileNoSampleSucceeds() {
    stored();
    when(tool.isEnabled()).thenReturn(true).thenThrow(new IllegalStateException("no database"));
    gauges.sample();

    when(clock.instant()).thenReturn(NOW.plus(Duration.ofHours(3)));

    assertThatIllegalStateException().isThrownBy(gauges::sample);
    assertThat(series("basetool_traderoute_snapshot_age_seconds"))
        .containsExactly("basetool_traderoute_snapshot_age_seconds 11100.0");
  }

  @Test
  void switchingOffWithdrawsTheAge() {
    stored();
    when(tool.isEnabled()).thenReturn(true, false);

    gauges.sample();
    gauges.sample();

    assertThat(series("basetool_traderoute_enabled"))
        .containsExactly("basetool_traderoute_enabled 0.0");
    assertThat(series("basetool_traderoute_snapshot_age_seconds")).isEmpty();
  }

  @Test
  void withoutDataThereIsNoAge() {
    stored();
    when(tool.isEnabled()).thenReturn(true);
    when(data.readAt()).thenReturn(Optional.empty());

    gauges.sample();

    assertThat(series("basetool_traderoute_snapshot_age_seconds")).isEmpty();
  }

  @Test
  void thePriceRowsShowByTheirAgeBandWhateverTheSwitch() {
    stored();

    gauges.sample();

    assertThat(series("basetool_uex_price_rows"))
        .containsExactlyInAnyOrder(
            "basetool_uex_price_rows{freshness=\"fresh\"} 30.0",
            "basetool_uex_price_rows{freshness=\"stale\"} 20.0",
            "basetool_uex_price_rows{freshness=\"expired\"} 10.0");
  }

  private void stored() {
    when(catalogue.priceRowAges(NOW.minus(Duration.ofDays(7)), NOW.minus(Duration.ofDays(15))))
        .thenReturn(new PriceRowAges(30, 20, 10));
    when(data.readAt()).thenReturn(Optional.of(NOW.minus(Duration.ofMinutes(5))));
  }

  private List<String> series(String name) {
    return registry.scrape().lines().filter(line -> line.startsWith(name)).toList();
  }
}
