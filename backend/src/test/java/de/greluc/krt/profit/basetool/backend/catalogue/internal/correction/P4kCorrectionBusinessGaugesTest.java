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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

/**
 * {@code basetool_p4k_corrections_live{source}} counts the live corrections per source
 * (REQ-P4K-091, REQ-OBS-022).
 */
class P4kCorrectionBusinessGaugesTest {

  @Test
  void eachSourceIsRegisteredAtZero_andReadsItsCountOnEverySample() {
    P4kCorrectionRepository repository = mock(P4kCorrectionRepository.class);
    when(repository.countBySourceAndLiftedAtIsNull(P4kCorrectionSource.CURATOR)).thenReturn(3L, 2L);
    when(repository.countBySourceAndLiftedAtIsNull(P4kCorrectionSource.SCMDB)).thenReturn(7L, 7L);
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    P4kCorrectionBusinessGauges gauges = new P4kCorrectionBusinessGauges(repository);

    gauges.register(registry);
    Gauge curator = gauge(registry, P4kCorrectionSource.CURATOR);
    Gauge scmdb = gauge(registry, P4kCorrectionSource.SCMDB);
    assertThat(registry.find(CatalogueMetricNames.P4K_CORRECTIONS_LIVE).gauges()).hasSize(2);
    assertThat(curator.value()).isZero();
    assertThat(scmdb.value()).isZero();

    gauges.sample();
    assertThat(curator.value()).isEqualTo(3.0);
    assertThat(scmdb.value()).isEqualTo(7.0);

    gauges.sample();
    assertThat(curator.value()).isEqualTo(2.0);
  }

  /**
   * Reads the gauge of one source.
   *
   * @param registry the registry
   * @param source the source
   * @return the gauge
   */
  private static Gauge gauge(SimpleMeterRegistry registry, P4kCorrectionSource source) {
    return registry
        .get(CatalogueMetricNames.P4K_CORRECTIONS_LIVE)
        .tag(CatalogueMetricNames.TAG_SOURCE, source.name())
        .gauge();
  }
}
