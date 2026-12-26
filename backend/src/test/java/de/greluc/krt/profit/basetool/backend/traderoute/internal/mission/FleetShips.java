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

import de.greluc.krt.profit.basetool.backend.mission.api.RouteUnit;

/** Ships of a crew board for tests. */
final class FleetShips {

  private FleetShips() {}

  /**
   * Makes the caller the owner of a hangar ship.
   *
   * @param ship the ship
   * @return the same ship as its owner reads it
   */
  static FleetShip owned(FleetShip ship) {
    RouteUnit unit = ship.unit();
    return new FleetShip(
        new RouteUnit(
            unit.id(),
            unit.name(),
            unit.shipTypeId(),
            unit.hangarShipId(),
            unit.owner(),
            unit.ownerOnRoster(),
            true,
            true),
        ship.typeName(),
        ship.typeNameDe(),
        ship.hangarShipId(),
        ship.values(),
        ship.scu(),
        ship.obstacle());
  }

  /**
   * Takes the owner of a hangar ship off the roster, which makes the ship count as its type.
   *
   * @param ship the ship
   * @return the same unit as the board reads it then
   */
  static FleetShip offRoster(FleetShip ship) {
    RouteUnit unit = ship.unit();
    return new FleetShip(
        new RouteUnit(
            unit.id(),
            unit.name(),
            unit.shipTypeId(),
            unit.hangarShipId(),
            unit.owner(),
            false,
            unit.ownShip(),
            unit.aboard()),
        ship.typeName(),
        ship.typeNameDe(),
        null,
        null,
        ship.scu(),
        ship.obstacle());
  }
}
