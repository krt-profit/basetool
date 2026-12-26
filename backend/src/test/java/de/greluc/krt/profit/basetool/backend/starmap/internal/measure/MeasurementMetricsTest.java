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

package de.greluc.krt.profit.basetool.backend.starmap.internal.measure;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What Prometheus reads of the measurements (REQ-MAP-007). */
class MeasurementMetricsTest {

  private static final Pattern BUCKET =
      Pattern.compile("basetool_starmap_measurement_duration_seconds_bucket\\{le=\"([0-9.E-]+)\"}");

  @Test
  @DisplayName("the buckets tell measurements far below a millisecond apart and reach ten seconds")
  void theBucketsFitAMeasurement() {
    PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    new MeasurementMetrics(registry).record(MeasurementOutcome.COMPLETE, 140_000);

    List<Double> bounds =
        BUCKET
            .matcher(registry.scrape())
            .results()
            .map((MatchResult bucket) -> Double.valueOf(bucket.group(1)))
            .toList();

    assertThat(bounds).filteredOn(bound -> bound < 0.001).hasSizeGreaterThan(5);
    assertThat(bounds.getFirst()).isBetween(0.00005, 0.0001);
    assertThat(bounds.getLast()).isEqualTo(10.0);
  }
}
