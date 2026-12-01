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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * One ship type whose status a catalogue trigger changed, as the trigger hands it to every {@link
 * ShipTypeStatusObserver} (REQ-P4K-081).
 *
 * @param shipTypeId the ship type
 * @param from its status before the trigger
 * @param to its status after the trigger, never equal to {@code from}
 */
public record ShipTypeStatusChange(
    @NotNull UUID shipTypeId, @NotNull ShipTypeStatus from, @NotNull ShipTypeStatus to) {

  /**
   * Refuses a change that changes nothing.
   *
   * @param shipTypeId the ship type
   * @param from its status before the trigger
   * @param to its status after the trigger
   * @throws IllegalArgumentException when {@code from} equals {@code to}
   */
  public ShipTypeStatusChange {
    if (from == to) {
      throw new IllegalArgumentException("A status change changes the status");
    }
  }

  /**
   * Whether the type became a concept ship.
   *
   * @return {@code true} when only the status after the trigger is a concept ship
   */
  public boolean becameConceptShip() {
    return to.isConceptShip() && !from.isConceptShip();
  }

  /**
   * Whether the type left the concept ships for the game's flight-ready types.
   *
   * @return {@code true} when the type was a concept ship and is now flight ready
   */
  public boolean becameFlightReady() {
    return from.isConceptShip() && to == ShipTypeStatus.FLIGHT_READY;
  }
}
