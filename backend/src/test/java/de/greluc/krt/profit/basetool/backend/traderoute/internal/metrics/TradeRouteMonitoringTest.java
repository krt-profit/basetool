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

import de.greluc.krt.profit.basetool.backend.support.RepositoryRoot;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The dashboard of the route tool reads only the tool's own metrics (REQ-TRADE-182). */
class TradeRouteMonitoringTest {

  private static final String DASHBOARD = "monitoring/grafana/dashboards/16-trade-routes.json";
  private static final Pattern METRIC = Pattern.compile("[a-z]+(?:_[a-z0-9]+)+(?=[{\\[) ]|$)");

  private static final Set<String> SCHEDULED_JOBS =
      Set.of(
          "basetool_scheduled_job_last_success_timestamp_seconds",
          "basetool_scheduled_job_duration_seconds_sum",
          "basetool_scheduled_job_duration_seconds_count",
          "basetool_scheduled_job_items_total");

  private static final Set<String> FLIGHTS =
      Set.of("basetool_traderoute_flights_total", "basetool_traderoute_flight_conflicts_total");

  private static final Set<String> ROUTE_TOOL =
      Set.of(
          exposed(TradeRouteMetricNames.JOBS, "_total"),
          exposed(TradeRouteMetricNames.JOB_DURATION, "_seconds_bucket"),
          exposed(TradeRouteMetricNames.JOB_REFUSALS, "_total"),
          exposed(TradeRouteMetricNames.ENABLED, ""),
          exposed(TradeRouteMetricNames.SNAPSHOT_AGE, "_seconds"),
          exposed(TradeRouteMetricNames.PRICE_ROWS, ""));

  @Test
  void everyPanelQueriesAMetricOfTheRouteTool() throws IOException {
    List<String> queries = queries();

    assertThat(queries).isNotEmpty().allSatisfy(query -> assertThat(metrics(query)).isNotEmpty());
    assertThat(queries.stream().flatMap(query -> metrics(query).stream()).distinct())
        .containsExactlyInAnyOrderElementsOf(
            Stream.of(SCHEDULED_JOBS, ROUTE_TOOL, FLIGHTS).flatMap(Set::stream).toList());
  }

  private static List<String> queries() throws IOException {
    JsonNode dashboard =
        JsonMapper.builder()
            .build()
            .readTree(Files.readString(RepositoryRoot.find().resolve(DASHBOARD)));
    return dashboard.findValues("expr").stream().map(JsonNode::asString).toList();
  }

  private static List<String> metrics(String query) {
    return METRIC
        .matcher(query)
        .results()
        .map(MatchResult::group)
        .filter(name -> name.startsWith("basetool_"))
        .toList();
  }

  private static String exposed(String meter, String suffix) {
    return meter.replace('.', '_') + suffix;
  }
}
