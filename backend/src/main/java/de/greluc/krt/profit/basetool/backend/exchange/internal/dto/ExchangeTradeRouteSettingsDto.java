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

import org.jetbrains.annotations.NotNull;

/**
 * The minutes a member's routes are computed with (REQ-TXCH-008).
 *
 * @param version the version of the member's own values, 0 while they set none
 * @param stopOverheads the minutes per stop
 * @param convoySurcharges the minutes per further ship of a convoy
 */
public record ExchangeTradeRouteSettingsDto(
    long version,
    @NotNull ExchangeTradeStopMinutesDto stopOverheads,
    @NotNull ExchangeTradeStopMinutesDto convoySurcharges) {

  /**
   * Minutes by the kind of place a stop is at.
   *
   * @param spaceStation at a space station
   * @param city in a city
   * @param outpost at an outpost
   * @param other at any other place
   */
  public record ExchangeTradeStopMinutesDto(int spaceStation, int city, int outpost, int other) {}
}
