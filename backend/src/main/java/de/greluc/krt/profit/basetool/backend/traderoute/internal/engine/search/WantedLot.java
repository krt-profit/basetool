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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoLot;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Cargo a route is to carry, whatever its prices are today.
 *
 * @param commodityId the commodity
 * @param buyStop the landing it is bought at, counted from zero in flying order
 * @param sellStop the later landing it is sold at
 * @param scuPerShip how much each ship carries, in the order of the ships
 */
public record WantedLot(
    @NotNull UUID commodityId,
    int buyStop,
    int sellStop,
    @NotNull @Unmodifiable List<Integer> scuPerShip) {

  /** Copies the list. */
  public WantedLot {
    scuPerShip = List.copyOf(scuPerShip);
  }

  /** Returns what one ship carries of it, under the commodity's number and without a price. */
  @NotNull
  CargoLot of(int ship, int commodity) {
    return new CargoLot(commodity, buyStop, sellStop, scuPerShip.get(ship), 0, 0);
  }

  /**
   * Returns the same cargo on a route with one more stop.
   *
   * @param position the position of that stop
   * @return the cargo at the landings of the longer route
   */
  @NotNull
  public WantedLot withStopAt(int position) {
    return new WantedLot(
        commodityId, movedBy(position, buyStop), movedBy(position, sellStop), scuPerShip);
  }

  private static int movedBy(int position, int landing) {
    return landing >= position ? landing + 1 : landing;
  }
}
