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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import org.jetbrains.annotations.NotNull;

/** What a member's own flight was started from; mission flights stay off the exchange. */
public enum ExchangeFlightSource {
  /** A computed route nobody stored. */
  COMPUTED,
  /** One of the member's saved routes. */
  SAVED,
  /** A route of an org unit's list. */
  UNIT,
  /** A route opened by its share code. */
  SHARED;

  /**
   * Translates the source of a member's own flight.
   *
   * @param kind the source
   * @return its name on the exchange
   * @throws IllegalArgumentException for a mission flight
   */
  @NotNull
  public static ExchangeFlightSource of(@NotNull FlightSourceKind kind) {
    return switch (kind) {
      case COMPUTED -> COMPUTED;
      case SAVED -> SAVED;
      case UNIT -> UNIT;
      case SHARED -> SHARED;
      case MISSION ->
          throw new IllegalArgumentException("A mission flight is not shown on the exchange");
    };
  }
}
