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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How long a stop takes besides its loading (REQ-TRADE-014, REQ-TRADE-038).
 *
 * @param overheadMinutes the time of arrival and departure together, for every kind of place
 * @param convoySurchargeMinutes the time each further loading ship adds, for every kind of place
 */
public record StopOverheads(
    @NotNull @Unmodifiable Map<LocationKind, Integer> overheadMinutes,
    @NotNull @Unmodifiable Map<LocationKind, Integer> convoySurchargeMinutes) {

  private static final int SECONDS_PER_MINUTE = 60;

  /** Copies the maps. */
  public StopOverheads {
    overheadMinutes = Map.copyOf(overheadMinutes);
    convoySurchargeMinutes = Map.copyOf(convoySurchargeMinutes);
  }

  /**
   * Joins the times per kind. Both must hold a value for every kind.
   *
   * @param overheads the overheads
   * @param convoySurcharges the surcharges
   * @return the times the engine computes with
   */
  @NotNull
  public static StopOverheads of(
      @NotNull KindMinutes overheads, @NotNull KindMinutes convoySurcharges) {
    return new StopOverheads(overheads.byKind(), convoySurcharges.byKind());
  }

  /**
   * Returns the overhead of a stop.
   *
   * @param kind the kind of the stop's place
   * @return the seconds
   */
  public int overheadSeconds(@NotNull LocationKind kind) {
    return seconds(overheadMinutes, kind);
  }

  /**
   * Returns what each ship beyond the first that loads or unloads adds to a stop.
   *
   * @param kind the kind of the stop's place
   * @return the seconds
   */
  public int convoySurchargeSeconds(@NotNull LocationKind kind) {
    return seconds(convoySurchargeMinutes, kind);
  }

  private static int seconds(
      @NotNull Map<LocationKind, Integer> minutes, @NotNull LocationKind kind) {
    return Objects.requireNonNull(minutes.get(kind)) * SECONDS_PER_MINUTE;
  }
}
