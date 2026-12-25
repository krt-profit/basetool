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

import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.BoxRate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * What a stop costs in time where the game data states nothing, bound from {@code
 * traderoute.time.*}.
 *
 * @param stopOverhead the time of arrival and departure
 * @param convoySurcharge what each further loading ship of a convoy adds
 * @param autoLoad the values of automatic loading while the game's are not imported
 * @param elevatorPerBox what a box takes at a freight elevator
 * @param dockPerTransfer what a job takes at a loading dock
 */
public record RouteTimeSettings(
    @DefaultValue @NotNull @Valid StopOverhead stopOverhead,
    @DefaultValue @NotNull @Valid ConvoySurcharge convoySurcharge,
    @DefaultValue @NotNull @Valid AutoLoad autoLoad,
    @DefaultValue("PT20S") @NotNull @DurationMin(seconds = 1) @DurationMax(hours = 1)
        Duration elevatorPerBox,
    @DefaultValue("PT5M") @NotNull @DurationMin(seconds = 1) @DurationMax(hours = 1)
        Duration dockPerTransfer) {

  /**
   * The values of automatic loading in version 4.10.0, one per box size of {@link #SIZES}
   * (REQ-TRADE-016).
   *
   * @param baseSeconds the seconds of a loading or unloading job
   * @param boxSeconds the seconds of each box, by ascending size
   * @param baseFee the aUEC of a job
   * @param boxFees the aUEC of each box, by ascending size
   */
  public record AutoLoad(
      @DefaultValue("120") @Min(0) int baseSeconds,
      @DefaultValue({"2", "3", "5", "8", "12", "15", "18"})
          @NotNull
          @Size(min = SIZE_COUNT, max = SIZE_COUNT)
          List<@NotNull @Min(0) Integer> boxSeconds,
      @DefaultValue("150") @Min(0) int baseFee,
      @DefaultValue({"30", "55", "100", "190", "360", "495", "680"})
          @NotNull
          @Size(min = SIZE_COUNT, max = SIZE_COUNT)
          List<@NotNull @Min(0) Integer> boxFees) {

    /** The box sizes in SCU the values belong to. */
    private static final List<Integer> SIZES = List.of(1, 2, 4, 8, 16, 24, 32);

    private static final int SIZE_COUNT = 7;

    @NotNull
    BoxRate seconds() {
      return rate(baseSeconds, boxSeconds);
    }

    @NotNull
    BoxRate fee() {
      return rate(baseFee, boxFees);
    }

    @NotNull
    private static BoxRate rate(int base, @NotNull List<Integer> perBox) {
      return new BoxRate(
          base,
          IntStream.range(0, SIZE_COUNT)
              .boxed()
              .collect(Collectors.toMap(SIZES::get, index -> (double) perBox.get(index))));
    }
  }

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
