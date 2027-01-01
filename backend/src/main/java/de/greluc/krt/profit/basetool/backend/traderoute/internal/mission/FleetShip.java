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

import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutSight;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteUnit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ShipGrids;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The ship a mission unit would fly a route with today.
 *
 * @param unit the unit
 * @param typeName the name of its ship type, or {@code null} without a ship
 * @param typeNameDe the German name of the type, or {@code null} without one
 * @param hangarShipId the hangar ship whose loadout counts, or {@code null} when the ship counts as
 *     its type
 * @param values what the ship can do with its loadout, or {@code null} for a type
 * @param scu its whole hold
 * @param obstacle why the unit cannot join a fleet, or {@code null} when it can
 * @param grids anonymous evidence from the selected outfit, null for a type or stored summary
 */
record FleetShip(
    @NotNull RouteUnit unit,
    @Nullable String typeName,
    @Nullable String typeNameDe,
    @Nullable UUID hangarShipId,
    @Nullable RouteShipValues values,
    int scu,
    @Nullable FleetObstacle obstacle,
    @Nullable ShipGrids grids) {

  FleetShip(
      @NotNull RouteUnit unit,
      @Nullable String typeName,
      @Nullable String typeNameDe,
      @Nullable UUID hangarShipId,
      @Nullable RouteShipValues values,
      int scu,
      @Nullable FleetObstacle obstacle) {
    this(unit, typeName, typeNameDe, hangarShipId, values, scu, obstacle, null);
  }

  /**
   * Turns the ship into an entry of a route request, which names no hangar ship.
   *
   * @param startingCapital the aUEC it starts with, or {@code null} for unlimited
   * @param reservedScu the SCU it keeps free
   * @param quantumDriveId the chosen drive, or {@code null} for the ship's own
   * @return the entry
   */
  @NotNull
  RouteShipEntry entry(
      @Nullable Long startingCapital, int reservedScu, @Nullable UUID quantumDriveId) {
    return new RouteShipEntry(
        Objects.requireNonNull(unit.shipTypeId()),
        null,
        null,
        quantumDriveId,
        reservedScu,
        startingCapital,
        null,
        values);
  }

  /**
   * Whether an entry a job computed with is this ship as it is today.
   *
   * @param entry the entry
   * @return {@code false} when the type, the hold or the ship's own drive differs
   */
  boolean isIn(@NotNull RouteShipEntry entry) {
    RouteShipValues asked = entry.values();
    if (entry.ships() != 1 || !Objects.equals(unit.shipTypeId(), entry.shipTypeId())) {
      return false;
    }
    if (values == null || asked == null) {
      return values == null && asked == null;
    }
    return entry.quantumDriveId() == null ? values.performsLike(asked) : holdsLike(asked);
  }

  /**
   * Restates an entry this ship {@link #isIn} with what the ship itself brings, so that nothing is
   * left of the loadout the entry was computed with. A chosen drive hides the ship's own one.
   *
   * @param computed the entry
   * @return the entry a plan is stored with
   */
  @NotNull
  RouteShipEntry restated(@NotNull RouteShipEntry computed) {
    RouteShipEntry today = computed.withValues(values);
    return computed.quantumDriveId() == null ? today : today.withoutOwnDrive();
  }

  /**
   * Restates what a plan counts with for this ship: the hold is the ship's own, and so is a drive
   * out of its loadout. A chosen drive stays, and so does the type's where the own one is unknown.
   *
   * @param planned the ship as the plan was computed
   * @param computed its entry, which this ship {@link #isIn}
   * @return the ship a plan is stored with
   */
  @NotNull
  RouteJobShip restated(@NotNull RouteJobShip planned, @NotNull RouteShipEntry computed) {
    if (values == null) {
      return planned;
    }
    return planned.withValues(
        computed.quantumDriveId() != null || values.drive() == null
            ? values.withDrive(planned.values().drive())
            : values);
  }

  /**
   * Whether the ship holds what some values say, in the same boxes. A type always does.
   *
   * @param planned the values
   * @return {@code false} when the size of the hold or the box sizes differ
   */
  boolean holdsLike(@NotNull RouteShipValues planned) {
    return values == null || values.withDrive(planned.drive()).performsLike(planned);
  }

  /**
   * Whether the ship's own drive flies like the one some values name. A type always does.
   *
   * @param planned the values
   * @return {@code false} when another drive or other values count today
   */
  boolean fliesLike(@NotNull RouteShipValues planned) {
    return values == null || RouteShipDrive.flySame(values.drive(), planned.drive());
  }

  /**
   * Whether the caller may see the loadout the ship counts with today (REQ-TRADE-104).
   *
   * @param sight which loadouts they may see
   * @return {@code true} as well for a ship that counts as its type
   */
  boolean showsLoadout(@NotNull LoadoutSight sight) {
    return hangarShipId == null || sight.shows(hangarShipId, hangarShipId);
  }

  /**
   * Makes the unit a member of a fleet with what the mission manager set for it.
   *
   * @param entry the entry the plan was computed with
   * @return the member
   */
  @NotNull
  FleetMember member(@NotNull RouteShipEntry entry) {
    return new FleetMember(
        unit.id(),
        unit.name(),
        hangarShipId,
        hangarShipId != null,
        entry.startingCapital(),
        entry.reservedScu(),
        entry.quantumDriveId());
  }
}
