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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettings;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What Prometheus reads of the route jobs (REQ-TRADE-178). */
class RouteJobMetricsTest {

  private static final Pattern BUCKET =
      Pattern.compile(
          "basetool_traderoute_job_duration_seconds_bucket\\{lane=\"search\",length=\"short\","
              + "type=\"search\",le=\"([0-9.]+)\"}");

  private final PrometheusMeterRegistry registry =
      new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
  private final RouteJobMetrics metrics =
      new RouteJobMetrics(registry, BoundProperties.defaults(TradeRouteProperties.class));

  @Test
  void aWebSearchCutByTheDeadlineCountsOnceByItsStops() {
    metrics.ended(RouteJobKind.SEARCH, 5, RouteJobChannel.WEB, RouteJobOutcome.DEADLINE);

    assertThat(countedJobs())
        .containsExactly(
            "basetool_traderoute_jobs_total{channel=\"web\",lane=\"search\",length=\"short\","
                + "outcome=\"deadline\",type=\"search\"} 1.0");
  }

  @Test
  void aSearchOverSixStopsOfAnExchangeClientIsLongAndNamesNoClient() {
    metrics.ended(
        RouteJobKind.OPTIMISE, 6, new RouteJobChannel("versekit"), RouteJobOutcome.STOPPED);

    assertThat(countedJobs())
        .containsExactly(
            "basetool_traderoute_jobs_total{channel=\"exchange\",lane=\"search\",length=\"long\","
                + "outcome=\"stopped\",type=\"optimise_pinned\"} 1.0");
  }

  @ParameterizedTest
  @CsvSource({
    "SEARCH, search, search",
    "OPTIMISE, search, optimise_pinned",
    "REPLAN, fast, replan_cargo",
    "CHECK, fast, replan_cargo",
    "CANDIDATES, fast, candidates",
    "ALTERNATIVES, fast, alternatives"
  })
  void everyBlockCountsInItsLane(RouteJobKind kind, String lane, String type) {
    metrics.ended(kind, 2, RouteJobChannel.WEB, RouteJobOutcome.COMPLETED);

    assertThat(countedJobs())
        .singleElement()
        .asString()
        .contains("lane=\"" + lane + "\"", "type=\"" + type + "\"");
  }

  @Test
  void everySeriesExistsAtZeroBeforeTheFirstJob() {
    assertThat(series("basetool_traderoute_jobs_total"))
        .hasSize(180)
        .allMatch(line -> line.endsWith(" 0.0"));
    assertThat(series("basetool_traderoute_job_duration_seconds_count"))
        .hasSize(10)
        .allMatch(line -> line.endsWith(" 0"));
    assertThat(series("basetool_traderoute_job_refusals_total"))
        .containsExactlyInAnyOrder(
            "basetool_traderoute_job_refusals_total{reason=\"search_lane_full\"} 0.0",
            "basetool_traderoute_job_refusals_total{reason=\"long_slot_full\"} 0.0",
            "basetool_traderoute_job_refusals_total{reason=\"exchange_slot_busy\"} 0.0",
            "basetool_traderoute_job_refusals_total{reason=\"fast_lane_full\"} 0.0",
            "basetool_traderoute_job_refusals_total{reason=\"edit_limit\"} 0.0",
            "basetool_traderoute_job_refusals_total{reason=\"budget\"} 0.0",
            "basetool_traderoute_job_refusals_total{reason=\"daily_cap\"} 0.0");
  }

  @Test
  void aRefusalCountsUnderItsReasonAlone() {
    metrics.refused(RouteJobRefusal.LONG_SLOT_FULL);

    assertThat(series("basetool_traderoute_job_refusals_total"))
        .filteredOn(line -> !line.endsWith(" 0.0"))
        .containsExactly("basetool_traderoute_job_refusals_total{reason=\"long_slot_full\"} 1.0");
  }

  @Test
  void theBucketsEndAtTheDeadline() {
    assertThat(buckets(registry)).hasSize(11).endsWith(45.0, 60.0);
  }

  @Test
  void aShorterDeadlineCutsTheBuckets() {
    PrometheusMeterRegistry other = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    new RouteJobMetrics(other, TradeRouteSettings.withDeadline(Duration.ofSeconds(10)));

    assertThat(buckets(other)).endsWith(5.0, 10.0);
  }

  @Test
  void aComputationIsTimedByItsShape() {
    metrics.computed(RouteJobKind.REPLAN, 7, Duration.ofMillis(1500));

    assertThat(series("basetool_traderoute_job_duration_seconds_sum"))
        .filteredOn(line -> !line.endsWith(" 0.0"))
        .containsExactly(
            "basetool_traderoute_job_duration_seconds_sum{lane=\"fast\",length=\"long\","
                + "type=\"replan_cargo\"} 1.5");
  }

  private List<String> countedJobs() {
    return series("basetool_traderoute_jobs_total").stream()
        .filter(line -> !line.endsWith(" 0.0"))
        .toList();
  }

  private List<String> series(String name) {
    return registry.scrape().lines().filter(line -> line.startsWith(name + "{")).toList();
  }

  private static List<Double> buckets(PrometheusMeterRegistry registry) {
    return BUCKET
        .matcher(registry.scrape())
        .results()
        .map(bucket -> Double.valueOf(bucket.group(1)))
        .toList();
  }
}
