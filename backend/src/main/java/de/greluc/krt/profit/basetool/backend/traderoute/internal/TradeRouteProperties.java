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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the trade-route module, bound from {@code traderoute.*} and checked at startup.
 *
 * @param limits how many stops a route has at most
 * @param availability which grades make a price row probably available
 * @param snapshot how long the data in memory is used
 * @param time what a stop costs in time
 * @param search what a search returns
 * @param jobs how route jobs run
 * @param deviation when a stored route's change is highlighted
 * @param ratings how the members' reports count
 * @param flight how long flights are kept
 * @param edit how routes are edited
 */
@Validated
@ConfigurationProperties(prefix = "traderoute")
public record TradeRouteProperties(
    @DefaultValue @NotNull @Valid StopLimits limits,
    @DefaultValue @NotNull @Valid Availability availability,
    @DefaultValue @NotNull @Valid Snapshot snapshot,
    @DefaultValue @NotNull @Valid RouteTimeSettings time,
    @DefaultValue @NotNull @Valid Search search,
    @DefaultValue @NotNull @Valid Jobs jobs,
    @DefaultValue @NotNull @Valid Deviation deviation,
    @DefaultValue @NotNull @Valid Ratings ratings,
    @DefaultValue @NotNull @Valid Flight flight,
    @DefaultValue @NotNull @Valid Edit edit) {

  /** The most edit steps a browser tab can be told to keep. */
  private static final int MOST_HISTORY_STEPS = 200;

  /** The lowest inventory grade UEX reports, an empty terminal. */
  private static final int LOWEST_GRADE = 1;

  /** The most alternatives a result can carry. */
  private static final int MOST_ALTERNATIVES = 9;

  /** Room for a search and the edit steps a member may have at a time. */
  private static final int FEWEST_KEPT = 5;

  /** The largest share a price can fall by. */
  private static final int HIGHEST_PERCENT = 100;

  /** The most half-lives a report counts for; its weight is negligible long before. */
  private static final int MOST_HALF_LIVES = 20;

  /** The highest inventory grade UEX reports, a full terminal. */
  private static final int HIGHEST_GRADE = 7;

  /** The fewest members the privacy policy allows a combined value to stand for. */
  private static final int FEWEST_FOR_VALUE = 3;

  /** The fewest members the privacy policy allows a distribution to stand for. */
  private static final int FEWEST_FOR_DISTRIBUTION = 5;

  /**
   * Returns the rules a price row is judged by.
   *
   * @param limits the age limits
   * @return the age limits and the grades
   */
  @NotNull
  PriceRules priceRules(@NotNull TradePriceLimits limits) {
    return new PriceRules(limits, availability.minBuyGrade(), availability.maxSellGrade());
  }

  /**
   * The two stop limits (REQ-TRADE-033). A round trip's return counts towards neither.
   *
   * @param search the most stops a search plans
   * @param route the most stops any route holds, through editing, stored or flown
   */
  public record StopLimits(
      @DefaultValue("10") @Min(RouteRequestLimits.MIN_STOPS) @Max(RouteRequestLimits.MAX_STOPS)
          int search,
      @DefaultValue("10") @Min(RouteRequestLimits.MIN_STOPS) @Max(RouteRequestLimits.MAX_STOPS)
          int route) {

    /**
     * Whether every route a search plans fits the route limit; startup fails when it does not.
     *
     * @return {@code true} when the search limit does not exceed the route limit
     */
    @AssertTrue(message = "traderoute.limits.search must not exceed traderoute.limits.route")
    public boolean isSearchWithinRoute() {
      return search <= route;
    }
  }

  /**
   * What a search returns (REQ-TRADE-037).
   *
   * @param alternatives the most routes beside the best one
   */
  public record Search(@DefaultValue("4") @Min(0) @Max(MOST_ALTERNATIVES) int alternatives) {}

  /**
   * How route jobs run (REQ-TRADE-041, REQ-TRADE-042). A queue counts what may wait beside the jobs
   * that run.
   *
   * @param deadline how long a computation may take
   * @param budget how many jobs a member may start within a minute
   * @param shortQueue how many short searches may wait
   * @param longQueue how many long searches may wait
   * @param fastQueue how many edit steps may wait
   * @param kept how many jobs of a member stay readable; a further one ends the oldest
   * @param redisEnabled whether the replicas share the jobs through Redis
   */
  public record Jobs(
      @DefaultValue("PT1M") @NotNull @DurationMin(seconds = 1) @DurationMax(minutes = 10)
          Duration deadline,
      @DefaultValue("30") @Min(1) int budget,
      @DefaultValue("4") @Min(0) int shortQueue,
      @DefaultValue("2") @Min(0) int longQueue,
      @DefaultValue("16") @Min(0) int fastQueue,
      @DefaultValue("40") @Min(FEWEST_KEPT) int kept,
      @DefaultValue("false") boolean redisEnabled) {}

  /**
   * How routes are edited (REQ-TRADE-049).
   *
   * @param historySteps how many edit steps a tab of the planner keeps
   */
  public record Edit(@DefaultValue("50") @Min(1) @Max(MOST_HISTORY_STEPS) int historySteps) {}

  /**
   * When a stored route's change is highlighted (REQ-TRADE-085).
   *
   * @param priceChangePercent from which change of a price on, in percent of the stored one
   */
  public record Deviation(
      @DefaultValue("10") @Min(1) @Max(HIGHEST_PERCENT) int priceChangePercent) {}

  /**
   * How the members' reports about stops count (REQ-TRADE-117, REQ-TRADE-121, REQ-TRADE-125).
   *
   * @param halfLife after which time a report weighs half
   * @param lifetimeHalfLives after how many half-lives a report stops counting
   * @param minMembers from how many members on an aggregate and its distribution are shown
   * @param reportBudget how many reports a member may make within an hour, on the web and through
   *     connected applications together
   * @param cleanupCron when the ended reports are deleted, as a cron expression in UTC; {@code -}
   *     switches the cleanup off
   */
  public record Ratings(
      @DefaultValue @NotNull @Valid HalfLife halfLife,
      @DefaultValue("4") @Min(1) @Max(MOST_HALF_LIVES) int lifetimeHalfLives,
      @DefaultValue @NotNull @Valid MinMembers minMembers,
      @DefaultValue("60") @Min(1) int reportBudget,
      @DefaultValue(CLEANUP_CRON) @NotBlank String cleanupCron) {

    /** When the ended reports are deleted unless configured otherwise. */
    public static final String CLEANUP_CRON = "0 40 3 * * *";

    /**
     * Reads when the ended reports are deleted.
     *
     * @return the schedule of the cleanup
     */
    @NotNull
    public JobSchedule cleanupSchedule() {
      return new JobSchedule(cleanupCron);
    }
  }

  /**
   * How long flights are kept (REQ-TRADE-149, REQ-TRADE-150).
   *
   * @param expiry after which time without a write a running flight ends
   * @param historyRetention how long an ended flight stays in its member's history
   * @param cleanupCron when the flights are cleaned up, as a cron expression in UTC; {@code -}
   *     switches the cleanup off
   */
  public record Flight(
      @DefaultValue("P7D") @NotNull @DurationMin(hours = 1) Duration expiry,
      @DefaultValue("P90D") @NotNull @DurationMin(days = 1) Duration historyRetention,
      @DefaultValue(CLEANUP_CRON) @NotBlank String cleanupCron) {

    /** When the flights are cleaned up unless configured otherwise. */
    public static final String CLEANUP_CRON = "0 50 3 * * *";

    /**
     * Reads when the flights are cleaned up.
     *
     * @return the schedule of the cleanup
     */
    @NotNull
    public JobSchedule cleanupSchedule() {
      return new JobSchedule(cleanupCron);
    }
  }

  /**
   * After which time a report of each scale weighs half.
   *
   * @param danger for the danger of a place
   * @param bugs for the bugs of a terminal
   * @param availability for the availability of a commodity
   */
  public record HalfLife(
      @DefaultValue("P14D") @NotNull @DurationMin(hours = 1) Duration danger,
      @DefaultValue("P30D") @NotNull @DurationMin(hours = 1) Duration bugs,
      @DefaultValue("P7D") @NotNull @DurationMin(hours = 1) Duration availability) {

    /**
     * Picks the half-life of a scale.
     *
     * @param scale the scale
     * @return its half-life
     */
    @NotNull
    public Duration of(@NotNull RatingScale scale) {
      return switch (scale) {
        case DANGER -> danger;
        case BUGS -> bugs;
        case AVAILABILITY -> availability;
      };
    }
  }

  /**
   * From how many members on the parts of an aggregate are shown, the same for every scale. Fewer
   * would come close to showing what a single member reported.
   *
   * @param value for the aggregate itself; it moves a threshold from then on as well
   * @param distribution for the share of each value
   */
  public record MinMembers(
      @DefaultValue("3") @Min(FEWEST_FOR_VALUE) int value,
      @DefaultValue("5") @Min(FEWEST_FOR_DISTRIBUTION) int distribution) {

    /**
     * Whether members are enough for an aggregate.
     *
     * @param members how many report
     * @return {@code true} when there may be one
     */
    public boolean allowValue(long members) {
      return members >= value;
    }

    /**
     * Whether members are enough for the distribution of an aggregate.
     *
     * @param members how many report
     * @return {@code true} when it may be shown
     */
    public boolean allowDistribution(long members) {
      return members >= distribution;
    }
  }

  /**
   * The data a replica computes on (REQ-TRADE-043).
   *
   * @param maxAge after which time it is read again, which brings another replica's changes in
   */
  public record Snapshot(
      @DefaultValue("PT15M") @NotNull @DurationMin(seconds = 1) Duration maxAge) {}

  /**
   * The grades at which stock and demand are probably there (REQ-TRADE-005).
   *
   * @param minBuyGrade the lowest stock grade to buy at
   * @param maxSellGrade the highest stock grade to sell at
   */
  public record Availability(
      @DefaultValue("3") @Min(LOWEST_GRADE) @Max(HIGHEST_GRADE) int minBuyGrade,
      @DefaultValue("5") @Min(LOWEST_GRADE) @Max(HIGHEST_GRADE) int maxSellGrade) {}
}
