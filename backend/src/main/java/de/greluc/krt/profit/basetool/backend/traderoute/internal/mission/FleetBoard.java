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
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutSight;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownUnit;
import java.util.List;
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
   * Whether the caller may see what the ship of a stored plan or a flight was fitted with
   * (REQ-TRADE-104).
   *
   * @param flown the unit as the plan or the flight keeps it
   * @param sight which loadouts they may see
   * @return {@code true} as well for a ship type; {@code false} for everyone but the ship's owner
   *     and admins once the unit no longer carries the ship, and for everyone but admins once the
   *     ship has left the hangar
   */
  boolean showsLoadoutOf(@NotNull FlownUnit flown, @NotNull LoadoutSight sight) {
    return !flown.withLoadout()
        || sight.shows(
            flown.hangarShipId(), find(flown.unitId()).map(FleetShip::hangarShipId).orElse(null));
  }

  /**
   * Finds the loadouts of a stored plan or a flight that the caller may not see (REQ-TRADE-104).
   * Without a fleet nobody can tell the owner of a ship, so only the circle sees them.
   *
   * @param loadoutDrives every entry that counts with a loadout
   * @param flown the units as the plan or the flight keeps them, in the order of the entries, or
   *     none
   * @param sight which loadouts they may see
   * @return what to conceal
   */
  @NotNull
  ConcealedDrives concealed(
      @NotNull ConcealedDrives loadoutDrives,
      @NotNull List<FlownUnit> flown,
      @NotNull LoadoutSight sight) {
    return loadoutDrives.where(index ->
        (index < flown.size() && flown.get(index).withLoadout())
            ? !showsLoadoutOf(flown.get(index), sight)
            : sight.reach() == LoadoutReach.OWN);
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
