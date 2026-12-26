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

import java.util.Arrays;
import org.jetbrains.annotations.Nullable;

/** The kind of device a member changes a flight on in the web, as the page says (REQ-TRADE-158). */
public enum FlightDevice {
  /** A phone. */
  PHONE,
  /** Any larger device. */
  DESKTOP;

  /** The request header a page names its device in. */
  public static final String HEADER = "X-Flight-Device";

  /**
   * Reads what a page says about its device. It is only shown, so an unknown word is no error.
   *
   * @param name the header's value, or {@code null}
   * @return the kind, or {@code null} for a missing or an unknown word
   */
  @Nullable
  public static FlightDevice of(@Nullable String name) {
    return Arrays.stream(values())
        .filter(device -> device.name().equals(name))
        .findFirst()
        .orElse(null);
  }
}
