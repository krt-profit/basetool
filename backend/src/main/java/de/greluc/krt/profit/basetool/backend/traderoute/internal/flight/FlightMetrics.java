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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Counts how flights start and end and which writes come too late (REQ-TRADE-180). */
@Component
class FlightMetrics {

  private static final String FLIGHTS = "basetool.traderoute.flights";
  private static final String CONFLICTS = "basetool.traderoute.flight.conflicts";

  private static final String STARTED = "started";

  /** Missions fly routes of their own, which carry another kind. */
  private static final String PERSONAL = "personal";

  private final Counter started;
  private final Map<FlightOutcome, Counter> ended;
  private final Map<Part, Counter> conflicts;

  /**
   * Registers every series, so that each starts at zero.
   *
   * @param registry the meters of the application
   */
  FlightMetrics(@NotNull MeterRegistry registry) {
    this.started = flights(registry, STARTED);
    this.ended = countersOf(FlightOutcome.class, outcome -> flights(registry, tag(outcome)));
    this.conflicts =
        countersOf(
            Part.class,
            part ->
                Counter.builder(CONFLICTS)
                    .description("Writes to a flight that were based on an older state.")
                    .tag("part", tag(part))
                    .register(registry));
  }

  @NotNull
  private static Counter flights(@NotNull MeterRegistry registry, @NotNull String outcome) {
    return Counter.builder(FLIGHTS)
        .description("Flights that started or ended.")
        .tag("kind", PERSONAL)
        .tag("outcome", outcome)
        .register(registry);
  }

  /** Counts a start once it is committed. */
  void started() {
    countCommitted(started);
  }

  /** Counts an end once it is committed. */
  void ended(@NotNull FlightOutcome outcome) {
    countCommitted(Objects.requireNonNull(ended.get(outcome)));
  }

  private static void countCommitted(@NotNull Counter counter) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            counter.increment();
          }
        });
  }

  /** Counts a refused write at once, since its transaction is rolled back. */
  void conflict(@NotNull Part part) {
    Objects.requireNonNull(conflicts.get(part)).increment();
  }

  @NotNull
  private static <E extends Enum<E>> Map<E, Counter> countersOf(
      @NotNull Class<E> type, @NotNull Function<E, Counter> counter) {
    return Arrays.stream(type.getEnumConstants())
        .collect(
            Collectors.toMap(
                Function.identity(), counter, (first, _) -> first, () -> new EnumMap<>(type)));
  }

  @NotNull
  private static String tag(@NotNull Enum<?> value) {
    return value.name().toLowerCase(Locale.ROOT);
  }

  /** What of a flight is locked on its own (REQ-TRADE-143). */
  enum Part {
    /** The step of the convoy. */
    POSITION,
    /** One loading job. */
    LOADING,
    /** The stops, the plan and the marks. */
    ROUTE
  }
}
