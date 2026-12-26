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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInPart;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Which factory parts that stand in for a loadout's change a route (REQ-TRADE-016). */
public final class RouteStandIns {

  private RouteStandIns() {}

  /**
   * Lists the parts that change what a route counts with.
   *
   * @param outfit what the loadout means
   * @param driveChosen whether the route has a drive of its own, so that the loadout's does not
   *     count
   * @return the parts in game order
   */
  @NotNull
  @Unmodifiable
  static List<StandInPart> of(@NotNull ShipOutfit outfit, boolean driveChosen) {
    return outfit.standIns().stream()
        .filter(part ->
            changesHold(part) || (!driveChosen && part.kind() == LoadoutSlotKind.QUANTUM_DRIVE))
        .toList();
  }

  /**
   * Whether one of the parts may change the hold.
   *
   * @param outfit what the loadout means
   * @return {@code true} when the hold is an estimate for that reason
   */
  public static boolean touchHold(@NotNull ShipOutfit outfit) {
    return outfit.standIns().stream().anyMatch(RouteStandIns::changesHold);
  }

  /** A slot that is no equipment any more may have held cargo. */
  private static boolean changesHold(@NotNull StandInPart part) {
    return part.kind() == null || part.kind() == LoadoutSlotKind.MODULE;
  }
}
