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

/** Whether a request's settings let a terminal or commodity into a route. */
public enum Admission {

  /** It never enters. */
  REFUSED,

  /** It enters. */
  ADMITTED,

  /** It enters although a setting speaks against it, because the member named it. */
  ADMITTED_MARKED;

  /**
   * Whether it enters.
   *
   * @return {@code true} unless refused
   */
  public boolean isAdmitted() {
    return this != REFUSED;
  }

  /**
   * Admits what the settings let in, and marks what the member named against them.
   *
   * @param passes whether the settings let it in
   * @param named whether the member named it
   * @return the admission
   */
  static Admission of(boolean passes, boolean named) {
    if (passes) {
      return ADMITTED;
    }
    return named ? ADMITTED_MARKED : REFUSED;
  }
}
