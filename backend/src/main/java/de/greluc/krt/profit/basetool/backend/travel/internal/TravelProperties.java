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

package de.greluc.krt.profit.basetool.backend.travel.internal;

import jakarta.validation.Valid;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the travel module, bound from {@code travel.*} and checked at startup.
 *
 * @param geometry how the geometry is kept
 * @param time the constants of the travel-time model
 */
@Validated
@ConfigurationProperties(prefix = "travel")
public record TravelProperties(
    @DefaultValue @NotNull @Valid Geometry geometry, @DefaultValue @NotNull @Valid Time time) {

  /**
   * How the geometry is kept in memory (REQ-TRADE-043).
   *
   * @param maxAge how long a geometry is used before its data is read again although no change was
   *     announced; it bounds how long a change made through another replica goes unseen
   */
  public record Geometry(
      @DefaultValue("PT15M") @NotNull @DurationMin(seconds = 1) Duration maxAge) {}

  /**
   * What the game states no value for (ADR-0471).
   *
   * @param alignment the allowance per quantum jump for alignment and calibration (REQ-TRADE-011)
   * @param crossing what one jump tunnel costs: approach, tuning, tunnel and exit (REQ-TRADE-013)
   */
  public record Time(
      @DefaultValue("PT10S") @NotNull @DurationMin(seconds = 0) Duration alignment,
      @DefaultValue("PT5M") @NotNull @DurationMin(seconds = 0) Duration crossing) {}
}
