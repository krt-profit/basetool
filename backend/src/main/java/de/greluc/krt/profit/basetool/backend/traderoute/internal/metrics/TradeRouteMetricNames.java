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

/**
 * Backend {@code basetool_*} metric names of the route tool (REQ-TRADE-117, REQ-TRADE-178,
 * REQ-TRADE-179, REQ-TRADE-180). The names are part of the dashboards and alerts under {@code
 * monitoring/}.
 */
public final class TradeRouteMetricNames {

  /** Counter {@code basetool_traderoute_jobs_total{lane,type,length,channel,outcome}}. */
  public static final String JOBS = "basetool.traderoute.jobs";

  /** Histogram {@code basetool_traderoute_job_duration_seconds{lane,type,length}}. */
  public static final String JOB_DURATION = "basetool.traderoute.job.duration";

  /** Counter {@code basetool_traderoute_job_refusals_total{reason}}. */
  public static final String JOB_REFUSALS = "basetool.traderoute.job.refusals";

  /** Gauge {@code basetool_traderoute_enabled}: {@code 1} while the tool is on, else {@code 0}. */
  public static final String ENABLED = "basetool.traderoute.enabled";

  /**
   * Gauge {@code basetool_traderoute_snapshot_age_seconds}: how long ago this replica read its
   * route data, absent while the tool is off.
   */
  public static final String SNAPSHOT_AGE = "basetool.traderoute.snapshot.age";

  /** Gauge {@code basetool_uex_price_rows{freshness}}: the price rows by age band. */
  public static final String PRICE_ROWS = "basetool.uex.price.rows";

  /** Counter {@code basetool_traderoute_stop_reports_total{scale,outcome}}. */
  public static final String STOP_REPORTS = "basetool.traderoute.stop.reports";

  /** Counter {@code basetool_traderoute_flights_total{kind,outcome}}. */
  public static final String FLIGHTS = "basetool.traderoute.flights";

  /** Counter {@code basetool_traderoute_flight_conflicts_total{part}}. */
  public static final String FLIGHT_CONFLICTS = "basetool.traderoute.flight.conflicts";

  /** Tag key: the lane, {@code search} or {@code fast}. */
  public static final String TAG_LANE = "lane";

  /** Tag key: the building block of REQ-TRADE-044. */
  public static final String TAG_TYPE = "type";

  /** Tag key: {@link RouteJobLength}. */
  public static final String TAG_LENGTH = "length";

  /** Tag key: {@code web} or {@code exchange}. */
  public static final String TAG_CHANNEL = "channel";

  /** Tag key: the age band of a price. */
  public static final String TAG_FRESHNESS = "freshness";

  /** Tag key: the scale of a report, {@code danger}, {@code bugs} or {@code availability}. */
  public static final String TAG_SCALE = "scale";

  private TradeRouteMetricNames() {}
}
