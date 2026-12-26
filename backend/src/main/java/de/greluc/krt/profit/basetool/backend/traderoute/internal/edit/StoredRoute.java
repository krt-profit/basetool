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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A stored route to compute anew.
 *
 * @param id its id
 * @param contentVersion the counter of its content
 * @param content the content
 * @param basedOn which of the member's own things count in the route the result is compared with
 */
public record StoredRoute(
    @NotNull UUID id,
    long contentVersion,
    @NotNull RouteContent content,
    @NotNull MemberHoldings basedOn) {

  /**
   * Takes a route as it is stored.
   *
   * @param id the route
   * @param contentVersion the counter of its content
   * @param content the content
   */
  public StoredRoute(@NotNull UUID id, long contentVersion, @NotNull RouteContent content) {
    this(id, contentVersion, content, content.holdings());
  }

  /**
   * Computes the route with something else, still compared with what is stored.
   *
   * @param other the content to compute
   * @return the route
   */
  @NotNull
  public StoredRoute computedAs(@NotNull RouteContent other) {
    return new StoredRoute(id, contentVersion, other, basedOn);
  }
}
