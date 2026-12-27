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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How long a report counts and how much (REQ-TRADE-121, REQ-TRADE-122).
 *
 * @param settings the half-lives and the lifetime
 * @param now the time to judge at
 * @param patchLiveAt since when the running patch is live, or {@code null} before the first one
 */
record RatingLife(
    @NotNull TradeRouteProperties.Ratings settings,
    @NotNull Instant now,
    @Nullable Instant patchLiveAt) {

  /**
   * Finds the time the aggregates stand for (REQ-TRADE-127).
   *
   * @param now the current time
   * @return the last full hour
   */
  @NotNull
  static Instant lastFullHour(@NotNull Instant now) {
    return now.truncatedTo(ChronoUnit.HOURS);
  }

  /**
   * Whether a report counts.
   *
   * @param scale its scale
   * @param reportedAt when it was made
   * @return {@code false} past its lifetime, or when a patch change ended it
   */
  boolean counts(@NotNull RatingScale scale, @NotNull Instant reportedAt) {
    return !reportedAt.isBefore(countsFrom(scale));
  }

  /**
   * Finds since when a report of a scale must have been made to count.
   *
   * @param scale the scale
   * @return the start of its lifetime, or the last patch change when that is later and ends it
   */
  @NotNull
  Instant countsFrom(@NotNull RatingScale scale) {
    Instant oldest = oldest(scale);
    return scale.endsWithPatch() && patchLiveAt != null && patchLiveAt.isAfter(oldest)
        ? patchLiveAt
        : oldest;
  }

  /**
   * Weighs a counting report by its age.
   *
   * @param scale its scale
   * @param reportedAt when it was made
   * @return one for a new report, half of it after each half-life
   */
  double weight(@NotNull RatingScale scale, @NotNull Instant reportedAt) {
    double age = Duration.between(reportedAt, now).toMillis();
    return Math.pow(0.5, Math.max(0, age) / settings.halfLife().of(scale).toMillis());
  }

  /**
   * Finds the earliest time a report of a scale may have been made at to count.
   *
   * @param scale the scale
   * @return the time
   */
  @NotNull
  Instant oldest(@NotNull RatingScale scale) {
    return now.minus(lifetime(scale));
  }

  /**
   * Finds until when a report counts unless a patch change ends it earlier.
   *
   * @param scale its scale
   * @param reportedAt when it was made
   * @return the time
   */
  @NotNull
  Instant until(@NotNull RatingScale scale, @NotNull Instant reportedAt) {
    return reportedAt.plus(lifetime(scale));
  }

  @NotNull
  private Duration lifetime(@NotNull RatingScale scale) {
    return settings.halfLife().of(scale).multipliedBy(settings.lifetimeHalfLives());
  }
}
