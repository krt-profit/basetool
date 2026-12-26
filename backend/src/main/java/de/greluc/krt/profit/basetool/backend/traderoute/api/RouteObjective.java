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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

/** What a search optimises (REQ-TRADE-021). */
public enum RouteObjective {

  /** The highest profit, optionally within a time limit. */
  MAX_PROFIT,

  /** The highest profit per hour. */
  PROFIT_PER_HOUR,

  /** The shortest duration that earns a minimum profit. */
  FASTEST;

  /**
   * Whether the objective weighs durations, so every ship needs a known drive.
   *
   * @return {@code true} for profit per hour and fastest
   */
  public boolean isTimed() {
    return switch (this) {
      case MAX_PROFIT -> false;
      case PROFIT_PER_HOUR, FASTEST -> true;
    };
  }
}
