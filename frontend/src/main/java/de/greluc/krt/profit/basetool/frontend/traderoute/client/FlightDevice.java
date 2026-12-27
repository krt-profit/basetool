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

package de.greluc.krt.profit.basetool.frontend.traderoute.client;

import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;

/** The kind of device a member changes a flight from, as the page tells it (REQ-TRADE-158). */
public enum FlightDevice {
  /** A page of phone width. */
  PHONE,
  /** Any wider page. */
  DESKTOP;

  /** The header that carries the kind from the page to the backend. */
  public static final String HEADER = "X-Flight-Device";

  /**
   * Adds the header to a request.
   *
   * @param device the kind, or {@code null} when the page told none
   * @return adds it, or leaves the headers as they are
   */
  @NotNull
  static Consumer<HttpHeaders> header(@Nullable FlightDevice device) {
    return headers -> {
      if (device != null) {
        headers.set(HEADER, device.name());
      }
    };
  }
}
