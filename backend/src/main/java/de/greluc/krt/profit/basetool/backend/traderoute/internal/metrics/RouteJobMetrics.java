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

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Counts and times route jobs (REQ-TRADE-178); every series starts at zero.
 *
 * <p>It does not know which jobs it counted. A caller reports an outcome only where its own write
 * ended the job in the shared store, so a stop that meets the end is counted once.
 */
@Component
public class RouteJobMetrics {

  /** The histogram's buckets; those from the deadline on give way to the deadline itself. */
  private static final List<Duration> BUCKETS =
      List.of(
          Duration.ofMillis(100),
          Duration.ofMillis(250),
          Duration.ofMillis(500),
          Duration.ofSeconds(1),
          Duration.ofSeconds(2),
          Duration.ofSeconds(5),
          Duration.ofSeconds(10),
          Duration.ofSeconds(20),
          Duration.ofSeconds(30),
          Duration.ofSeconds(45));

  private final Map<Ended, Counter> jobs = new HashMap<>();
  private final Map<Shape, Timer> durations = new HashMap<>();
  private final Map<RouteJobRefusal, Counter> refusals = new EnumMap<>(RouteJobRefusal.class);

  /**
   * Registers the meters.
   *
   * @param registry the registry
   * @param properties names the deadline
   */
  RouteJobMetrics(@NotNull MeterRegistry registry, @NotNull TradeRouteProperties properties) {
    Duration[] buckets = bucketsUpTo(properties.jobs().deadline());
    for (RouteJobKind kind : RouteJobKind.values()) {
      for (RouteJobLength length : RouteJobLength.values()) {
        Shape shape = new Shape(kind, length);
        durations.put(shape, timer(registry, shape, buckets));
        for (RouteJobOutcome outcome : RouteJobOutcome.values()) {
          jobs.put(new Ended(shape, false, outcome), counter(registry, shape, "web", outcome));
          jobs.put(new Ended(shape, true, outcome), counter(registry, shape, "exchange", outcome));
        }
      }
    }
    for (RouteJobRefusal reason : RouteJobRefusal.values()) {
      refusals.put(
          reason,
          Counter.builder(TradeRouteMetricNames.JOB_REFUSALS)
              .description("Route jobs not taken on, by reason (REQ-TRADE-178)")
              .tag(MetricNames.TAG_REASON, reason.label())
              .register(registry));
    }
  }

  @NotNull
  private static Timer timer(
      @NotNull MeterRegistry registry, @NotNull Shape shape, @NotNull Duration[] buckets) {
    return Timer.builder(TradeRouteMetricNames.JOB_DURATION)
        .description("Duration of a route computation (REQ-TRADE-178)")
        .tags(shape.tags())
        .serviceLevelObjectives(buckets)
        .register(registry);
  }

  @NotNull
  private static Counter counter(
      @NotNull MeterRegistry registry,
      @NotNull Shape shape,
      @NotNull String channel,
      @NotNull RouteJobOutcome outcome) {
    return Counter.builder(TradeRouteMetricNames.JOBS)
        .description("Route jobs by outcome (REQ-TRADE-178)")
        .tags(shape.tags())
        .tag(TradeRouteMetricNames.TAG_CHANNEL, channel)
        .tag(MetricNames.TAG_OUTCOME, outcome.label())
        .register(registry);
  }

  @NotNull
  private static Duration[] bucketsUpTo(@NotNull Duration deadline) {
    return Stream.concat(
            BUCKETS.stream().filter(bucket -> bucket.compareTo(deadline) < 0), Stream.of(deadline))
        .toArray(Duration[]::new);
  }

  /**
   * Counts a job that is over.
   *
   * @param kind what it computed
   * @param stops the most stops it planned
   * @param channel the way it was started
   * @param outcome how it ended
   */
  public void ended(
      @NotNull RouteJobKind kind,
      int stops,
      @NotNull RouteJobChannel channel,
      @NotNull RouteJobOutcome outcome) {
    Shape shape = new Shape(kind, RouteJobLength.of(stops));
    Objects.requireNonNull(jobs.get(new Ended(shape, channel.isExchange(), outcome))).increment();
  }

  /**
   * Times a computation, however many jobs it served.
   *
   * @param kind what it computed
   * @param stops the most stops it planned
   * @param duration how long it ran, without its wait in the queue
   */
  public void computed(@NotNull RouteJobKind kind, int stops, @NotNull Duration duration) {
    Objects.requireNonNull(durations.get(new Shape(kind, RouteJobLength.of(stops))))
        .record(duration);
  }

  /**
   * Counts a job that was not taken on.
   *
   * @param reason why
   */
  public void refused(@NotNull RouteJobRefusal reason) {
    Objects.requireNonNull(refusals.get(reason)).increment();
  }

  /**
   * What a job computes and how long its route is.
   *
   * @param kind what it computes
   * @param length how many stops it plans
   */
  private record Shape(@NotNull RouteJobKind kind, @NotNull RouteJobLength length) {

    @NotNull
    private Tags tags() {
      return Tags.of(
          TradeRouteMetricNames.TAG_LANE,
          kind.isSearch() ? "search" : "fast",
          TradeRouteMetricNames.TAG_TYPE,
          type(),
          TradeRouteMetricNames.TAG_LENGTH,
          length.label());
    }

    @NotNull
    private String type() {
      return switch (kind) {
        case SEARCH -> "search";
        case OPTIMISE -> "optimise_pinned";
        case REPLAN -> "replan_cargo";
        case CANDIDATES -> "candidates";
        case ALTERNATIVES -> "alternatives";
      };
    }
  }

  /**
   * One series of the job counter.
   *
   * @param shape the job's shape
   * @param exchange whether an exchange client started it
   * @param outcome how it ended
   */
  private record Ended(@NotNull Shape shape, boolean exchange, @NotNull RouteJobOutcome outcome) {}
}
