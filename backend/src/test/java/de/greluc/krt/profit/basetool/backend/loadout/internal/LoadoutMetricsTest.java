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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.lang.ref.Reference;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Every metric of the module exists at zero before its first event (REQ-LOADOUT-053). */
class LoadoutMetricsTest {

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

  @Test
  void everyGauge_existsAtZero_beforeTheFirstSample() {
    LoadoutBusinessGauges gauges =
        new LoadoutBusinessGauges(
            mock(LoadoutRepository.class),
            mock(ActiveLoadoutRepository.class),
            mock(LoadoutConditionCounts.class),
            mock(ShareCodes.class),
            mock(LoadoutShareReportRepository.class),
            mock(LoadoutValueReportRepository.class),
            mock(DisputedValueRepository.class),
            mock(LoadoutCalculator.class),
            Clock.systemUTC());
    gauges.register(registry);

    assertThat(registry.getMeters())
        .extracting(LoadoutMetricsTest::named)
        .containsExactlyInAnyOrder(
            "basetool.loadouts state=total",
            "basetool.loadouts state=active",
            "basetool.loadouts state=shared",
            "basetool.loadouts state=stale",
            "basetool.loadouts state=dormant",
            "basetool.loadout.reports kind=share state=open",
            "basetool.loadout.reports kind=share state=closed",
            "basetool.loadout.reports kind=value state=open",
            "basetool.loadout.reports kind=value state=closed",
            "basetool.loadout.report.oldest.open",
            "basetool.loadout.disputed.values");
    assertThat(registry.getMeters())
        .allSatisfy(meter ->
            assertThat(registry.get(meter.getId().getName()).tags(meter.getId().getTags()).gauge())
                .satisfies(gauge -> assertThat(gauge.value()).isZero()));
    // The registry holds the state of a gauge weakly; a collected one reads as NaN.
    Reference.reachabilityFence(gauges);
  }

  @Test
  void theCalculatorsTimer_existsAtZero_forEachOutcome() {
    assertThat(new LoadoutCalculationMetrics(registry)).isNotNull();

    for (String outcome : List.of("succeeded", "refused", "failed")) {
      Timer timer =
          registry
              .get(LoadoutMetricNames.CALCULATION)
              .tag(MetricNames.TAG_OUTCOME, outcome)
              .timer();
      assertThat(timer.count()).as(outcome).isZero();
    }
  }

  private static String named(Meter meter) {
    StringBuilder name = new StringBuilder(meter.getId().getName());
    meter
        .getId()
        .getTags()
        .forEach(tag -> name.append(' ').append(tag.getKey()).append('=').append(tag.getValue()));
    return name.toString();
  }
}
