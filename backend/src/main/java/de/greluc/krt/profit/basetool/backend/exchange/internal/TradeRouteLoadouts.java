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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** Finds what a client may do with the member's loadouts in the route tool (REQ-LXCH-010). */
@Component
@RequiredArgsConstructor
class TradeRouteLoadouts {

  private final ExchangeGate gate;

  /**
   * Asks once for one request of a client.
   *
   * @param caller the caller with its capabilities
   * @return what the client may do
   */
  @NotNull
  TradeRouteLoadoutAccess of(@NotNull Authentication caller) {
    return new TradeRouteLoadoutAccess(gate.holds(ExchangeCapability.LOADOUTS_READ, caller), gate);
  }
}
