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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.NoHoldReason;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** Why a mission unit cannot join a route's fleet (REQ-TRADE-099). */
@Getter
@RequiredArgsConstructor
public enum FleetObstacle {
  /** The unit has no ship. */
  NO_SHIP(
      TradeRouteProblemCode.TRADE_ROUTE_FLEET_UNIT_WITHOUT_SHIP, "error.traderoute.fleet.noShip"),

  /** The route tool does not offer the ship type. */
  NOT_OFFERED(
      TradeRouteProblemCode.TRADE_ROUTE_SHIP_NOT_OFFERED, "error.traderoute.ship.notOffered"),

  /** The ship type has no quantum drive. */
  NO_QUANTUM_DRIVE(
      TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_QUANTUM_DRIVE,
      "error.traderoute.ship.noQuantumDrive"),

  /** Nothing states how much the ship holds. */
  CARGO_UNKNOWN(NoHoldReason.CARGO_UNKNOWN),

  /** The ship has no cargo space. */
  NO_CARGO(NoHoldReason.NO_CARGO),

  /** The loadout leaves the ship no cargo space. */
  NO_CARGO_IN_LOADOUT(NoHoldReason.NO_CARGO_IN_LOADOUT);

  /** The code of the refusal. */
  private final TradeRouteProblemCode problemCode;

  /** The bundle key of the refusal. */
  private final String messageKey;

  FleetObstacle(@NotNull NoHoldReason reason) {
    this(reason.getProblemCode(), reason.getMessageKey());
  }

  /**
   * Translates the reason why a hold is none.
   *
   * @param reason the reason
   * @return the obstacle
   */
  @NotNull
  static FleetObstacle of(@NotNull NoHoldReason reason) {
    return switch (reason) {
      case CARGO_UNKNOWN -> CARGO_UNKNOWN;
      case NO_CARGO -> NO_CARGO;
      case NO_CARGO_IN_LOADOUT -> NO_CARGO_IN_LOADOUT;
    };
  }

  /**
   * Leaves out what the obstacle says about a loadout (REQ-TRADE-104).
   *
   * @param seesEquipment whether the reader may see the loadouts of the mission's ships
   * @return the obstacle as the reader is told it
   */
  @NotNull
  FleetObstacle toldTo(boolean seesEquipment) {
    return this == NO_CARGO_IN_LOADOUT && !seesEquipment ? NO_CARGO : this;
  }
}
