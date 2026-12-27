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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionFlightPart;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** What the mission of a flight decides and knows about it (REQ-TRADE-137, REQ-TRADE-173). */
public interface MissionFlightDesk {

  /**
   * Refuses a caller who neither belongs to the fleet's crews nor manages the mission.
   *
   * @param routeId the mission route
   * @param fleet the units that fly
   * @param memberId the caller
   * @throws org.springframework.security.access.AccessDeniedException for any other reader
   */
  void requireFlyer(@NotNull UUID routeId, @NotNull List<FlownUnit> fleet, @NotNull UUID memberId);

  /**
   * Refuses a caller who does not manage the mission.
   *
   * @param routeId the mission route
   * @throws org.springframework.security.access.AccessDeniedException for anybody else
   */
  void requireManager(@NotNull UUID routeId);

  /**
   * Whether a member belongs to the fleet's crews or the mission's leadership, asked without a
   * request.
   *
   * @param routeId the mission route
   * @param fleet the units that fly
   * @param memberId the member
   * @return {@code false} for a member who is neither, or any more
   */
  boolean flies(@NotNull UUID routeId, @NotNull List<FlownUnit> fleet, @NotNull UUID memberId);

  /**
   * Describes the caller's part in a mission flight.
   *
   * @param routeId the mission route
   * @param fleet the units that fly
   * @param ships what the flight counts with for each unit
   * @param loadoutDrives every ship of the flight that counts with a loadout
   * @return what the caller sees and may do
   */
  @NotNull
  Seat seatOf(
      @NotNull UUID routeId,
      @NotNull List<FlownUnit> fleet,
      @NotNull List<RouteJobShip> ships,
      @NotNull ConcealedDrives loadoutDrives);

  /**
   * Names members as a peer sees them.
   *
   * @param members the members
   * @return the ones that still have an account
   */
  @NotNull
  @Unmodifiable
  Map<UUID, UserReferenceDto> namesOf(@NotNull Collection<UUID> members);

  /**
   * Compares the ships of the fleet with what they can do today.
   *
   * @param routeId the mission route
   * @param fleet the units that fly
   * @param ships what the flight counts with for each unit
   * @return one entry per unit, in the order of the units
   */
  @NotNull
  @Unmodifiable
  List<ShipToday> shipsToday(
      @NotNull UUID routeId, @NotNull List<FlownUnit> fleet, @NotNull List<RouteJobShip> ships);

  /**
   * Records what happened and tells the mission's pages, in the caller's transaction.
   *
   * @param routeId the mission route
   * @param flightId the flight
   * @param memberId who did it, or {@code null} for whoever acts at present
   * @param event what happened
   */
  void happened(
      @NotNull UUID routeId,
      @NotNull UUID flightId,
      @Nullable UUID memberId,
      @NotNull FlightEvent event);

  /**
   * The caller's part in a mission flight.
   *
   * @param part what the caller may do
   * @param ships what the ship of each unit can do today
   * @param concealed the ships whose loadout the caller may not see (REQ-TRADE-104)
   * @param routeName what the mission route is called
   */
  record Seat(
      @NotNull MissionFlightPart part,
      @NotNull @Unmodifiable List<ShipToday> ships,
      @NotNull ConcealedDrives concealed,
      @NotNull String routeName) {

    /** Copies the list. */
    public Seat {
      ships = List.copyOf(ships);
    }
  }

  /**
   * What a unit's ship can do today.
   *
   * @param gone whether the unit no longer flies the hangar ship it started with
   * @param changed whether its loadout gives other values than the flight counts with
   * @param values its values, or {@code null} when it is gone or they come from no loadout
   */
  record ShipToday(boolean gone, boolean changed, @Nullable RouteShipValues values) {}
}
