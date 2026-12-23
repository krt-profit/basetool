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

import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.StopOverheads;
import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.EnumMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Whole minutes per kind of place; one that is absent takes the default (REQ-TRADE-014).
 *
 * @param spaceStation at a space station
 * @param outpost at an outpost
 * @param city in a city
 * @param other at any other place
 */
@Embeddable
public record KindMinutes(
    @Nullable @Min(0) @Max(MAX) Integer spaceStation,
    @Nullable @Min(0) @Max(MAX) Integer outpost,
    @Nullable @Min(0) @Max(MAX) Integer city,
    @Nullable @Min(0) @Max(MAX) Integer other) {

  /** The longest time a kind of place may take, two hours. */
  static final int MAX = 120;

  /** No value for any kind. */
  static final KindMinutes NONE = new KindMinutes(null, null, null, null);

  /**
   * Fills the absent values.
   *
   * @param defaults the values to take
   * @return the own values, and the default of every kind without one
   */
  @NotNull
  KindMinutes orElse(@NotNull KindMinutes defaults) {
    return new KindMinutes(
        spaceStation == null ? defaults.spaceStation : spaceStation,
        outpost == null ? defaults.outpost : outpost,
        city == null ? defaults.city : city,
        other == null ? defaults.other : other);
  }

  /**
   * Joins these overheads with the surcharges of further ships. Both hold a value for every kind.
   *
   * @param convoySurcharges the surcharges
   * @return the times the engine computes with
   */
  @NotNull
  StopOverheads with(@NotNull KindMinutes convoySurcharges) {
    return new StopOverheads(byKind(), convoySurcharges.byKind());
  }

  @NotNull
  private Map<LocationKind, Integer> byKind() {
    Map<LocationKind, Integer> minutes = new EnumMap<>(LocationKind.class);
    for (LocationKind kind : LocationKind.values()) {
      minutes.put(kind, of(kind));
    }
    return minutes;
  }

  @Nullable
  private Integer of(@NotNull LocationKind kind) {
    return switch (kind) {
      case SPACE_STATION -> spaceStation;
      case OUTPOST -> outpost;
      case CITY -> city;
      case OTHER -> other;
    };
  }
}
