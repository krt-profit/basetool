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

import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutReach;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteUnit;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A unit of the mission as a route's fleet can take it (REQ-TRADE-099, REQ-TRADE-104).
 *
 * @param id the unit
 * @param name its name
 * @param shipTypeId the type of its ship, or {@code null} without a ship
 * @param shipTypeName the name of the type, or {@code null} without a ship
 * @param shipTypeNameDe the German name of the type, or {@code null} without one
 * @param owner the owner of its hangar ship as the crew board names them, or {@code null} when the
 *     unit flies a type only
 * @param countsAsType whether a hangar ship counts as its type, since its owner left the roster
 * @param aboard whether the caller owns the ship or belongs to the crew
 * @param scu the whole hold a route would count with
 * @param obstacle why the unit cannot join, or {@code null} when it can
 */
public record MissionFleetUnit(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable UUID shipTypeId,
    @Nullable String shipTypeName,
    @Nullable String shipTypeNameDe,
    @Nullable UserReferenceDto owner,
    boolean countsAsType,
    boolean aboard,
    int scu,
    @Nullable FleetObstacle obstacle) {

  @NotNull
  static MissionFleetUnit of(@NotNull FleetShip ship, @NotNull LoadoutReach reach) {
    RouteUnit unit = ship.unit();
    return new MissionFleetUnit(
        unit.id(),
        unit.name(),
        unit.shipTypeId(),
        ship.typeName(),
        ship.typeNameDe(),
        unit.owner(),
        unit.hangarShipId() != null && ship.hangarShipId() == null,
        unit.aboard(),
        ship.scu(),
        ship.obstacle() == null ? null : ship.obstacle().toldTo(unit.showsLoadoutTo(reach)));
  }
}
