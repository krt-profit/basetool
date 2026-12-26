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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the starmap, bound from {@code starmap.*} and checked at startup.
 *
 * @param grouping how places are grouped
 * @param measure the limits of measuring
 * @param shops how the shops of a place show
 * @param filter the limits of the filters
 */
@Validated
@ConfigurationProperties(prefix = "starmap")
public record StarmapProperties(
    @DefaultValue @NotNull @Valid Grouping grouping,
    @DefaultValue @NotNull @Valid Measure measure,
    @DefaultValue @NotNull @Valid Shops shops,
    @DefaultValue @NotNull @Valid Filter filter) {

  /**
   * The limits of measuring (REQ-MAP-001, REQ-MAP-007).
   *
   * @param maxPoints the most points of a measurement, at most {@link #MAX_POINTS}
   * @param budget how many measurements a member may send per minute
   */
  public record Measure(
      @DefaultValue("10") @Min(MIN_POINTS) @Max(MAX_POINTS) int maxPoints,
      @DefaultValue("60") @Min(1) int budget) {

    /** The fewest points of a measurement. */
    public static final int MIN_POINTS = 2;

    /** The most points of a measurement, which the settings can only lower. */
    public static final int MAX_POINTS = 10;
  }

  /**
   * The limits of the filters (REQ-MAP-035).
   *
   * @param budget how many filter reads a member may send per minute
   */
  public record Filter(@DefaultValue("120") @Min(1) int budget) {}

  /**
   * How the shops of a place show (REQ-MAP-018).
   *
   * @param oldAfterDays from which age on a price is marked as old, in days
   */
  public record Shops(@DefaultValue("30") @Positive int oldAfterDays) {

    /**
     * Returns the age as a duration.
     *
     * @return the age from which on a price is old
     */
    @NotNull
    Duration oldAfter() {
      return Duration.ofDays(oldAfterDays);
    }
  }

  /**
   * How places are grouped by celestial body (REQ-MAP-011).
   *
   * @param maxDistance how far a place may lie from the centre of a planet or moon to belong to it,
   *     in kilometres
   */
  public record Grouping(@DefaultValue("100000") @Positive long maxDistance) {

    /** Metres in a kilometre. */
    private static final double METRES = 1_000;

    /**
     * Returns the distance in the unit of the stored positions.
     *
     * @return the distance in metres
     */
    public double maxDistanceMetres() {
      return maxDistance * METRES;
    }
  }
}
