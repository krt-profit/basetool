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

import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Which of a member's own things figures come from, since not every channel may read them
 * (REQ-TXCH-002, REQ-LXCH-010).
 *
 * @param hangarShip whether a ship of the hangar counts
 * @param loadout whether a stored loadout counts or was chosen
 */
public record MemberHoldings(boolean hangarShip, boolean loadout) {

  /** Nothing of the member counts. */
  public static final MemberHoldings NONE = new MemberHoldings(false, false);

  /**
   * Finds what counts in a route. One opened after its ship was given away names the ship only in
   * what it counts with.
   *
   * @param request the request
   * @param ships what the route counts with for each ship
   * @return what counts
   */
  @NotNull
  public static MemberHoldings of(
      @NotNull RouteRequest request, @NotNull List<RouteJobShip> ships) {
    return new MemberHoldings(
        request.ships().stream().anyMatch(ship -> ship.hangarShipId() != null)
            || ships.stream().anyMatch(ship -> ship.hangarShipId() != null),
        request.ships().stream().anyMatch(MemberHoldings::isLoadoutChosen)
            || ships.stream().anyMatch(MemberHoldings::isLoadoutCounted));
  }

  private static boolean isLoadoutChosen(@NotNull RouteShipEntry ship) {
    return ship.loadout() != null && ship.loadout().kind() == RouteLoadoutKind.STORED;
  }

  private static boolean isLoadoutCounted(@NotNull RouteJobShip ship) {
    RouteJobLoadout loadout = ship.loadout();
    return loadout != null && (loadout.loadoutId() != null || loadout.chosenGone());
  }

  /**
   * Adds what counts in something the figures are shown beside.
   *
   * @param others what counts there
   * @return what counts in either
   */
  @NotNull
  public MemberHoldings and(@NotNull MemberHoldings others) {
    return new MemberHoldings(hangarShip || others.hangarShip, loadout || others.loadout);
  }
}
