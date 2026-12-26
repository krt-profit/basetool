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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a member's own ship adds to a job's answer. It is never part of the shared result
 * (REQ-TRADE-040).
 *
 * @param shipTypeId its type
 * @param hangarShipId the member's hangar ship, or {@code null} for a catalogue type
 * @param plannedScu the hold it plans with, its whole hold less the reserve
 * @param values what the route counts with
 * @param loadout what its loadout means, or {@code null} for a catalogue type
 */
public record RouteJobShip(
    @NotNull UUID shipTypeId,
    @Nullable UUID hangarShipId,
    int plannedScu,
    @NotNull RouteShipValues values,
    @With @Nullable RouteJobLoadout loadout) {

  /**
   * Replaces a hangar ship by its type, so that nothing leads to the ship or its loadout
   * (REQ-TRADE-087).
   *
   * @return a ship of the type with the same hold and drive
   */
  @NotNull
  public RouteJobShip asType() {
    return new RouteJobShip(shipTypeId, null, plannedScu, values.withoutLoadoutReasons(), null);
  }

  /**
   * Names another drive the route counts with.
   *
   * @param drive the drive, or {@code null} for an unknown one
   * @return the same ship with that drive
   */
  @NotNull
  public RouteJobShip withDrive(@Nullable RouteShipDrive drive) {
    return new RouteJobShip(shipTypeId, hangarShipId, plannedScu, values.withDrive(drive), loadout);
  }

  /**
   * Leaves out which drive the route counts with.
   *
   * @return the same ship without its drive
   */
  @NotNull
  public RouteJobShip withoutDrive() {
    return withDrive(null);
  }

  /**
   * Leaves out everything its loadout says (REQ-TRADE-104).
   *
   * @return the same ship, which still tells whether it has a loadout
   */
  @NotNull
  public RouteJobShip withLoadoutConcealed() {
    return loadout == null ? this : withLoadout(RouteJobLoadout.CONCEALED);
  }

  /**
   * Names its quantum drive.
   *
   * @return the drive's item, or {@code null} when nothing names one
   */
  @JsonIgnore
  @Schema(hidden = true)
  @Nullable
  public UUID driveItemId() {
    return values.drive() == null ? null : values.drive().itemId();
  }
}
