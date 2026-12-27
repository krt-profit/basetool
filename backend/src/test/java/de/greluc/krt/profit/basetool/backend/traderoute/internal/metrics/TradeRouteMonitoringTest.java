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

import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.support.RepositoryRoot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopReportMetrics;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The dashboard and the alerts of the route tool read metrics and label values the tool has
 * (REQ-TRADE-181, REQ-TRADE-182).
 */
class TradeRouteMonitoringTest {

  private static final String DASHBOARD = "monitoring/grafana/dashboards/16-trade-routes.json";
  private static final String ALERTS = "monitoring/prometheus/alerts/business.yml";

  private static final Pattern METRIC = Pattern.compile("basetool(?:_[a-z0-9]+)+");
  private static final Pattern SELECTOR = Pattern.compile("(basetool(?:_[a-z0-9]+)+)\\{([^}]*)}");
  private static final Pattern LABEL = Pattern.compile("([a-z_]+)(?:=~|!~|!=|=)\"([^\"]*)\"");
  private static final Pattern ALERT =
      Pattern.compile("- alert: (TradeRoute\\w+)\\R\\s+expr: (.+)");

  private static final Set<String> DATA_JOBS =
      Set.of(
          "uex_price_sync",
          "uex_price_range_sync",
          "uex_distance_sync",
          "uex_jump_point_sync",
          "stop_rating_cleanup",
          "traderoute_flight_cleanup");

  private static final Set<String> SCHEDULED_JOBS =
      Set.of(
          "basetool_scheduled_job_last_success_timestamp_seconds",
          "basetool_scheduled_job_duration_seconds_sum",
          "basetool_scheduled_job_duration_seconds_count",
          "basetool_scheduled_job_items_total");

  private static final String SCHEDULED_JOB_ENABLED = "basetool_scheduled_job_enabled";

  private static final Set<String> FLIGHTS =
      Set.of(
          exposed(TradeRouteMetricNames.FLIGHTS, "_total"),
          exposed(TradeRouteMetricNames.FLIGHT_CONFLICTS, "_total"));

  private static final Set<String> ROUTE_TOOL =
      Set.of(
          exposed(TradeRouteMetricNames.JOBS, "_total"),
          exposed(TradeRouteMetricNames.JOB_DURATION, "_seconds_bucket"),
          exposed(TradeRouteMetricNames.JOB_REFUSALS, "_total"),
          exposed(TradeRouteMetricNames.ENABLED, ""),
          exposed(TradeRouteMetricNames.SNAPSHOT_AGE, "_seconds"),
          exposed(TradeRouteMetricNames.PRICE_ROWS, ""),
          "basetool_uex_price_ranges",
          "basetool_trade_price_member_reports_total",
          exposed(TradeRouteMetricNames.STOP_REPORTS, "_total"));

  @Test
  void everyPanelQueriesAMetricOfTheRouteTool() throws IOException {
    List<JsonNode> panels =
        StreamSupport.stream(dashboard().get("panels").spliterator(), false)
            .filter(panel -> !panel.get("type").asString().equals("row"))
            .toList();

    assertThat(panels)
        .isNotEmpty()
        .allSatisfy(panel ->
            assertThat(queriesOf(panel))
                .as(panel.get("title").asString())
                .isNotEmpty()
                .allSatisfy(query -> assertThat(metricsOf(query)).isNotEmpty()));
    assertThat(
            panels.stream()
                .flatMap(panel -> queriesOf(panel).stream())
                .flatMap(query -> metricsOf(query).stream())
                .distinct())
        .containsExactlyInAnyOrderElementsOf(
            Stream.of(SCHEDULED_JOBS, ROUTE_TOOL, FLIGHTS).flatMap(Set::stream).toList());
  }

  @Test
  void theDataJobsAreInTheirPanelsAndStalenessAlerts() throws IOException {
    List<String> panels =
        queriesOf(dashboard()).stream()
            .filter(query -> metricsOf(query).stream().anyMatch(SCHEDULED_JOBS::contains))
            .toList();
    String stale =
        expressionOf("ScheduledJobStale")
            + expressionOf("TradeRoutePriceSyncStale")
            + expressionOf("TradeRoutePriceRangeSyncStale");

    assertThat(panels).hasSize(3);
    assertThat(DATA_JOBS)
        .allSatisfy(job -> {
          assertThat(panels).allSatisfy(query -> assertThat(query).contains(job));
          assertThat(stale).contains(job);
        });
  }

  @Test
  void everyAlertReadsMetricsOfTheRouteTool() throws IOException {
    Map<String, String> alerts = alerts();

    assertThat(alerts)
        .containsOnlyKeys(
            "TradeRoutePriceSyncStale",
            "TradeRoutePriceRangeSyncStale",
            "TradeRouteSnapshotStale",
            "TradeRouteJobFailures",
            "TradeRouteSearchLaneSaturated",
            "TradeRouteDeadlineHits")
        .allSatisfy((_, expression) ->
            assertThat(metricsOf(expression))
                .isNotEmpty()
                .allMatch(metric ->
                    ROUTE_TOOL.contains(metric)
                        || SCHEDULED_JOBS.contains(metric)
                        || SCHEDULED_JOB_ENABLED.equals(metric)));
  }

  @Test
  void everySelectorNamesLabelValuesThatExist() throws IOException {
    Map<String, Set<String>> known = knownLabelValues();
    List<String> expressions =
        Stream.concat(queriesOf(dashboard()).stream(), alerts().values().stream()).toList();

    List<String> selected =
        expressions.stream()
            .flatMap(expression -> SELECTOR.matcher(expression).results())
            .flatMap(selector -> valuesOf(selector.group(1), selector.group(2)))
            .distinct()
            .toList();

    assertThat(selected)
        .contains("jobs_total outcome=lease_expired", "scheduled_job task=uex_price_sync")
        .allSatisfy(value -> assertThat(known.get(value.split(" ", 2)[0])).contains(value));
  }

  /** The label values of the meters at their start and of the scheduled jobs, by metric. */
  private static Map<String, Set<String>> knownLabelValues() {
    PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    new RouteJobMetrics(registry, BoundProperties.defaults(TradeRouteProperties.class));
    new StopReportMetrics(registry);
    Stream<String> meters =
        SELECTOR
            .matcher(registry.scrape())
            .results()
            .flatMap(series -> valuesOf(series.group(1), series.group(2)));
    Stream<String> scheduledJobs =
        Arrays.stream(ScheduledJob.values()).map(job -> "scheduled_job task=" + job.label());
    return Stream.concat(meters, scheduledJobs)
        .collect(Collectors.groupingBy(value -> value.split(" ", 2)[0], Collectors.toSet()));
  }

  /** Writes each value a selector names as "metric label=value"; the jobs' metrics are one. */
  private static Stream<String> valuesOf(String metric, String labels) {
    String family =
        metric.startsWith("basetool_scheduled_job_")
            ? "scheduled_job"
            : metric.replace("basetool_traderoute_", "");
    return LABEL
        .matcher(labels)
        .results()
        .flatMap(label ->
            Arrays.stream(label.group(2).split("\\|", -1))
                .map(value -> family + " " + label.group(1) + "=" + value));
  }

  private static JsonNode dashboard() throws IOException {
    return JsonMapper.builder()
        .build()
        .readTree(Files.readString(RepositoryRoot.find().resolve(DASHBOARD)));
  }

  private static List<String> queriesOf(JsonNode node) {
    return node.findValues("expr").stream().map(JsonNode::asString).toList();
  }

  private static Map<String, String> alerts() throws IOException {
    return ALERT
        .matcher(Files.readString(RepositoryRoot.find().resolve(ALERTS)))
        .results()
        .collect(Collectors.toMap(alert -> alert.group(1), alert -> alert.group(2)));
  }

  private static String expressionOf(String alert) throws IOException {
    return Files.readAllLines(RepositoryRoot.find().resolve(ALERTS)).stream()
        .dropWhile(line -> !line.strip().equals("- alert: " + alert))
        .skip(1)
        .findFirst()
        .orElseThrow();
  }

  private static List<String> metricsOf(String query) {
    return METRIC.matcher(query).results().map(MatchResult::group).toList();
  }

  private static String exposed(String meter, String suffix) {
    return meter.replace('.', '_') + suffix;
  }
}
