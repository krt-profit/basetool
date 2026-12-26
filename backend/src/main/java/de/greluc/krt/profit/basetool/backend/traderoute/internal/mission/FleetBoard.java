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

import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutReach;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the units of a mission fly today.
 *
 * @param ships one entry per unit, by the units' names
 */
record FleetBoard(@NotNull @Unmodifiable List<FleetShip> ships) {

  /** Copies the list. */
  FleetBoard {
    ships = List.copyOf(ships);
  }

  /**
   * Finds a unit's ship.
   *
   * @param unitId the unit
   * @return the unit's entry, or nothing when the mission has no such unit
   */
  @NotNull
  Optional<FleetShip> find(@NotNull UUID unitId) {
    return ships.stream().filter(ship -> ship.unit().id().equals(unitId)).findFirst();
  }

  /**
   * Whether the caller may see what a stored member was fitted with (REQ-TRADE-104).
   *
   * @param member the member of a stored fleet
   * @param reach whose loadouts they may see
   * @return {@code false} for everyone but an admin once the unit no longer carries the ship
   */
  boolean showsLoadoutOf(@NotNull FleetMember member, @NotNull LoadoutReach reach) {
    return reach == LoadoutReach.EVERY
        || find(member.unitId())
            .map(FleetShip::unit)
            .filter(unit -> Objects.equals(unit.hangarShipId(), member.hangarShipId()))
            .filter(unit -> unit.showsLoadoutTo(reach))
            .isPresent();
  }

  /**
   * Pairs the members of a fleet that still have a ship with it, in the fleet's order.
   *
   * @param fleet the members
   * @return the pairs
   */
  @NotNull
  @Unmodifiable
  List<Flown> flownBy(@NotNull List<FleetMember> fleet) {
    return fleet.stream()
        .flatMap(member ->
            find(member.unitId())
                .filter(ship -> ship.unit().shipTypeId() != null)
                .map(ship -> new Flown(member, ship))
                .stream())
        .toList();
  }

  /**
   * A member of a fleet with the ship its unit flies today.
   *
   * @param member the member
   * @param ship the ship
   */
  record Flown(@NotNull FleetMember member, @NotNull FleetShip ship) {}
}
