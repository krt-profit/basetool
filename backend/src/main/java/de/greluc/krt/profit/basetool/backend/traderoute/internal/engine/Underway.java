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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Where a flight stands when the rest of its route is planned (REQ-TRADE-044, ADR-0479). The rest
 * begins with the landing {@link #ABOARD}, which takes no time and hands over what the ships have
 * aboard; the terminal the convoy is at, or flies to, follows as landing one.
 *
 * @param placeId the place the convoy comes from, or {@code null} when it is unknown or there is
 *     none
 * @param cargo what is aboard, one entry per commodity
 * @param closed the trades done at the terminal the convoy is at
 */
public record Underway(
    @Nullable UUID placeId,
    @NotNull @Unmodifiable List<Cargo> cargo,
    @NotNull @Unmodifiable List<Closed> closed) {

  /** Stands for the cargo aboard among the terminals of a route. */
  public static final UUID ABOARD = new UUID(0, 0);

  /** The landing the convoy is at or flies to. */
  public static final int NEXT_LANDING = 1;

  /** Copies the lists. */
  public Underway {
    cargo = List.copyOf(cargo);
    closed = List.copyOf(closed);
  }

  /**
   * Some commodity the ships have aboard.
   *
   * @param commodityId the commodity
   * @param scuPerShip how much each ship has, in the order of the ships
   * @param price what an SCU of it cost on average, in hundredths of an aUEC
   */
  public record Cargo(
      @NotNull UUID commodityId, @NotNull @Unmodifiable List<Integer> scuPerShip, long price) {

    /** Copies the list. */
    public Cargo {
      scuPerShip = List.copyOf(scuPerShip);
    }
  }

  /**
   * A trade a ship has done, so that no plan repeats it.
   *
   * @param commodityId the commodity
   * @param side whether it was bought or sold
   * @param ship the ship's number
   */
  public record Closed(@NotNull UUID commodityId, @NotNull TradeSide side, int ship) {}
}
