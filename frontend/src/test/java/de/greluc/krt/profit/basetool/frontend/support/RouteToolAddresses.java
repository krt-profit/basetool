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

package de.greluc.krt.profit.basetool.frontend.support;

import java.util.Arrays;
import java.util.Set;

/** Tells the addresses of the route tool from every other one (REQ-TRADE-168). */
public final class RouteToolAddresses {

  private static final Set<String> SEGMENTS = Set.of("trade-routes", "stop-ratings");

  private RouteToolAddresses() {}

  /**
   * Whether an address belongs to the route tool.
   *
   * @param address a path, a path pattern or a link with a query
   * @return {@code true} when one of its segments names the tool or its stop ratings
   */
  public static boolean contains(String address) {
    return Arrays.stream(address.split("[/?#]")).anyMatch(SEGMENTS::contains);
  }
}
