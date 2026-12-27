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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import tools.jackson.databind.json.JsonMapper;

/** One backend with its own lanes. Its heart beats only when a test says so. */
final class JobReplica {

  final TradeRouteProperties properties;
  final MeterRegistry registry = new SimpleMeterRegistry();
  final RouteJobStore store;
  final RouteRunner runner;
  final RouteJobs jobs;

  JobReplica(SharedStore shared, Clock clock, TradeRouteLiveSync liveSync, Duration deadline) {
    this(shared, clock, liveSync, deadline, (_, found, _) -> Optional.of(found));
  }

  JobReplica(
      SharedStore shared,
      Clock clock,
      TradeRouteLiveSync liveSync,
      Duration deadline,
      ResultWriter writer) {
    properties = TradeRouteSettings.withDeadline(deadline);
    RouteJobMetrics metrics = new RouteJobMetrics(registry, properties);
    JobTally tally = new JobTally(shared, metrics);
    store = new RouteJobStore(shared, JsonMapper.builder().build(), clock, tally);
    JobLanes lanes = new JobLanes(properties, metrics);
    runner = new RouteRunner(store, lanes, writer, liveSync, properties, clock, tally);
    jobs = new RouteJobs(store, lanes, runner, writer, liveSync, properties, clock, tally);
  }

  void beat() {
    runner.renewLeases();
    runner.report();
  }
}
