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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flown;

/**
 * Where a flight stands: at a stop or on the leg after it (REQ-TRADE-138).
 *
 * @param step twice the stop's position, counted from zero, and one more on the leg after it
 */
public record ConvoyPosition(int step) {

  /** Where every flight starts. */
  public static final ConvoyPosition START = new ConvoyPosition(0);

  /**
   * Returns the stop the convoy is at or left last.
   *
   * @return its position
   */
  public int stop() {
    return step / 2;
  }

  /**
   * Tells whether the convoy flies.
   *
   * @return {@code true} on the leg after {@link #stop()}
   */
  public boolean isOnLeg() {
    return step % 2 == 1;
  }

  /**
   * Returns the first stop that is not done: the one the convoy is at or flies to.
   *
   * @return its position
   */
  public int openStop() {
    return (step + 1) / 2;
  }
}
