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

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * What a stop costs in time where the game data states nothing, bound from {@code
 * traderoute.time.*}.
 *
 * @param stopOverhead the time of arrival and departure
 * @param convoySurcharge what each further loading ship of a convoy adds
 */
public record RouteTimeSettings(
    @DefaultValue @NotNull @Valid StopOverhead stopOverhead,
    @DefaultValue @NotNull @Valid ConvoySurcharge convoySurcharge) {

  /**
   * The default overhead of a stop in minutes per kind of place (REQ-TRADE-014).
   *
   * @param spaceStation at a space station
   * @param outpost at an outpost
   * @param city in a city
   * @param other at any other place
   */
  public record StopOverhead(
      @DefaultValue("4") @Min(0) @Max(KindMinutes.MAX) int spaceStation,
      @DefaultValue("5") @Min(0) @Max(KindMinutes.MAX) int outpost,
      @DefaultValue("10") @Min(0) @Max(KindMinutes.MAX) int city,
      @DefaultValue("5") @Min(0) @Max(KindMinutes.MAX) int other) {

    @NotNull
    KindMinutes minutes() {
      return new KindMinutes(spaceStation, outpost, city, other);
    }
  }

  /**
   * The default surcharge of a convoy in minutes per kind of place (REQ-TRADE-038).
   *
   * @param spaceStation at a space station
   * @param outpost at an outpost
   * @param city in a city
   * @param other at any other place
   */
  public record ConvoySurcharge(
      @DefaultValue("1") @Min(0) @Max(KindMinutes.MAX) int spaceStation,
      @DefaultValue("1") @Min(0) @Max(KindMinutes.MAX) int outpost,
      @DefaultValue("2") @Min(0) @Max(KindMinutes.MAX) int city,
      @DefaultValue("1") @Min(0) @Max(KindMinutes.MAX) int other) {

    @NotNull
    KindMinutes minutes() {
      return new KindMinutes(spaceStation, outpost, city, other);
    }
  }
}
