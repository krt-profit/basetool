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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Why a ship has no room for cargo (REQ-TRADE-018). */
@Getter
@RequiredArgsConstructor
public enum NoHoldReason {
  /** Nothing states how much the ship holds. */
  CARGO_UNKNOWN(
      TradeRouteProblemCode.TRADE_ROUTE_SHIP_CARGO_UNKNOWN, "error.traderoute.ship.cargoUnknown"),
  /** The ship type has no cargo space. */
  NO_CARGO(TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_CARGO, "error.traderoute.ship.noCargo"),
  /** The loadout leaves the ship no cargo space. */
  NO_CARGO_IN_LOADOUT(
      TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_CARGO, "error.traderoute.ship.noCargoInLoadout");

  /** The code of the refusal. */
  private final TradeRouteProblemCode problemCode;

  /** The bundle key of the refusal. */
  private final String messageKey;
}
