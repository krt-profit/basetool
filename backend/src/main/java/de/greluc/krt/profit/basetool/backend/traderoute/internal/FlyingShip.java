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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.travel.api.Avoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A ship of a route with what the travel model needs of it.
 *
 * @param ship the ship as the engine takes it
 * @param hangarShipId the member's hangar ship, or {@code null} for a catalogue type
 * @param hold its whole hold
 * @param known the drive it flies with, or {@code null} when it is unknown
 * @param size its landing pad size, or {@code null} when unknown
 * @param loadout what its loadout means, or {@code null} for a catalogue type
 */
record FlyingShip(
    @NotNull RouteShip ship,
    @Nullable UUID hangarShipId,
    @NotNull ShipHold hold,
    ShipDrive.@Nullable Known known,
    @Nullable LandingPadSize size,
    @Nullable RouteJobLoadout loadout) {

  /**
   * Returns the values of its drive.
   *
   * @return the values, or {@code null} when they are unknown
   */
  @Nullable
  QuantumDrive drive() {
    return known == null ? null : known.values();
  }

  /**
   * Tells the member what the route counts with for this ship.
   *
   * @return its values and what its loadout means
   */
  @NotNull
  RouteJobShip described() {
    return new RouteJobShip(
        ship.shipTypeId(),
        hangarShipId,
        ship.plannedScu(),
        new RouteShipValues(
            hold.scu(),
            hold.containerSizes(),
            hold.certainty() == ShipHold.Certainty.ESTIMATED,
            known == null ? null : RouteShipDrive.of(known)),
        loadout);
  }

  /**
   * Describes how ships fly a leg together: each different drive once and the size of the largest
   * ship. While one drive is unknown no leg has a time, so none is named.
   *
   * @param ships the ships
   * @param avoided what they must not fly through
   * @return the conditions every leg of the route is computed under
   */
  @NotNull
  static TravelConditions conditionsOf(
      @NotNull List<FlyingShip> ships, @NotNull Avoidances avoided) {
    boolean timed = ships.stream().allMatch(ship -> ship.drive() != null);
    List<QuantumDrive> drives =
        timed
            ? ships.stream().flatMap(ship -> Stream.ofNullable(ship.drive())).distinct().toList()
            : List.of();
    LandingPadSize largest =
        ships.stream()
            .flatMap(ship -> Stream.ofNullable(ship.size()))
            .max(Comparator.naturalOrder())
            .orElse(null);
    return new TravelConditions(drives, avoided, largest);
  }
}
