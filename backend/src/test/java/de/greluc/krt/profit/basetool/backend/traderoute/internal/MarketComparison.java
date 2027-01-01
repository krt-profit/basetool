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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/** Offline replay of public market observations (REQ-TRADE-045). */
final class MarketComparison {
  private static final JsonMapper JSON =
      JsonMapper.builder()
          .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
          .enable(
              DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
              DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
              DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
          .build();

  private MarketComparison() {}

  /**
   * Writes one JSON line per comparison group followed by input coverage.
   *
   * @param args absolute export path, time to trade and tolerance in minutes, and hold in SCU
   * @throws IOException if the local JSON Lines file cannot be read
   * @throws IllegalArgumentException if the arguments are invalid, a duration or matching window
   *     exceeds the supported time range or an observation lacks its key or receipt time or
   *     violates input order
   * @throws tools.jackson.core.JacksonException if a line does not match the export format
   */
  public static void main(String @NotNull [] args) throws IOException {
    if (args.length != 4 || !Path.of(args[0]).isAbsolute()) {
      throw new IllegalArgumentException("Set -ProuteObservations to the absolute JSON Lines path");
    }
    var settings = new Settings(minutes(args[1]), minutes(args[2]), Integer.parseInt(args[3]));
    try (BufferedReader input = Files.newBufferedReader(Path.of(args[0]))) {
      Summary counts =
          compare(input, settings, result -> System.out.println(JSON.writeValueAsString(result)));
      System.out.println(JSON.writeValueAsString(counts));
    }
  }

  @NotNull
  private static Duration minutes(@NotNull String value) {
    try {
      return Duration.ofMinutes(Long.parseLong(value));
    } catch (ArithmeticException overflow) {
      throw new IllegalArgumentException("ETA or tolerance exceeds the duration range", overflow);
    }
  }

  /**
   * Replays each market in receipt order, emitting completed groups as it reads.
   *
   * @param input one public quote per JSON line
   * @param settings time to trade, matching tolerance and hold size
   * @param sink destination for each completed group
   * @return input counts across all groups
   * @throws IOException if the next line cannot be read
   * @throws IllegalArgumentException if a matching window exceeds the supported time range or a row
   *     lacks its key or receipt time or violates the strict order by terminal, commodity, receipt
   *     and observation ID
   * @throws tools.jackson.core.JacksonException if a line does not match the export format
   */
  @NotNull
  static Summary compare(
      @NotNull BufferedReader input,
      @NotNull Settings settings,
      @NotNull Consumer<MarketReplay.Result> sink)
      throws IOException {
    MarketObservation previous = null;
    MarketReplay replay = null;
    long rows = 0;
    long excluded = 0;
    long revisions = 0;
    for (String line; (line = input.readLine()) != null; ) {
      rows++;
      MarketObservation row = JSON.readValue(line, MarketObservation.class);
      if (row == null
          || row.observationId() <= 0
          || row.firstSeenAt() == null
          || row.terminalId() == null
          || row.materialId() == null
          || (previous != null && MarketObservation.ORDER.compare(previous, row) >= 0)) {
        throw new IllegalArgumentException("Invalid or unordered observation at line " + rows);
      }
      if (replay != null && !previous.sameSeries(row)) {
        replay.finish(sink);
        replay = null;
      }
      previous = row;
      if (!row.timed()) {
        excluded++;
        continue;
      }
      if (replay == null) {
        replay = new MarketReplay(settings, row);
      }
      if (!replay.accept(row)) {
        revisions++;
      }
    }
    if (replay != null) {
      replay.finish(sink);
    }
    return new Summary(rows, excluded, revisions);
  }

  /** Forecast horizon from receipt to the trade, later matching window and one ship's capacity. */
  record Settings(@NotNull Duration eta, @NotNull Duration tolerance, int holdScu) {
    /**
     * Checks the forecast window and the ship's cargo capacity.
     *
     * @param eta time from receipt to the planned trade
     * @param tolerance additional time allowed for a matching report
     * @param holdScu whole SCU available for this commodity
     * @throws IllegalArgumentException if the horizon is not positive, the tolerance is negative or
     *     the hold is outside the planner's limits
     */
    Settings {
      if (!eta.isPositive()
          || tolerance.isNegative()
          || holdScu < 1
          || holdScu > RouteRequestLimits.MAX_HOLD_SCU) {
        throw new IllegalArgumentException("Invalid ETA, tolerance or hold size");
      }
    }
  }

  /** Row counts across markets, including observations ineligible to start new decisions. */
  record Summary(long rows, long excluded, long revisions) {}
}
