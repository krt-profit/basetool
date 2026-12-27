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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import de.greluc.krt.profit.basetool.backend.platform.api.ObserverSpi;
import java.util.Collection;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Reacts to ships leaving the missions that carry them, inside the transaction that causes it (plan
 * §5.3); implemented by the mission module, whose units may carry the ship. Every implementation
 * joins the caller's transaction ({@code MANDATORY}).
 */
@ObserverSpi
public interface ShipLeavesMissionsObserver {

  /**
   * Locks the mission units that carry the given ships, in ascending id order. A transaction that
   * releases ships in more than one call locks the units of all of them before the first one; the
   * caller holds the ships' row locks.
   *
   * @param shipIds the ships that may leave their missions
   */
  void lockUnitsOf(@NotNull Collection<UUID> shipIds);

  /**
   * Ships leave the mission units that carry them, for the given cause: every unit, or only those
   * of unfinished missions when {@link ShipLeaveCause#leavesFinishedMissions()} says the finished
   * ones keep their ship. The units are locked as {@link #lockUnitsOf(Collection)} does. It is
   * called while the ships' rows still exist, so for {@link ShipLeaveCause#DELETED} before the
   * ships are deleted.
   *
   * @param shipIds the ships that leave their missions
   * @param cause why they leave them, carried by the gap notice
   * @return the number of mission units released
   */
  int shipsLeave(@NotNull Collection<UUID> shipIds, @NotNull ShipLeaveCause cause);

  /**
   * Ships of an account merge's source leave the mission units that carry them, as {@link
   * #shipsLeave(Collection, ShipLeaveCause)} does, before the merge moves the source's unit
   * responsibilities onto the target: a unit the source is responsible for addresses its gap notice
   * to the target (REQ-HANGAR-041).
   *
   * @param shipIds the ships that leave their missions
   * @param cause why they leave them, carried by the gap notice
   * @param merge the account merge the ships leave in
   * @return the number of mission units released
   */
  int shipsLeave(
      @NotNull Collection<UUID> shipIds,
      @NotNull ShipLeaveCause cause,
      @NotNull AccountMerge merge);

  /**
   * Every ship of a departing member is about to be removed by the one set-based delete of the
   * account deletion (REQ-DATA-008); whatever references them lets go of them first, with the cause
   * {@link ShipLeaveCause#DELETED}.
   *
   * <p>Works through set-based statements and projections only: a managed entity that references
   * the member, a ship included, aborts the deletion's flush.
   *
   * @param ownerId the departing member whose ships are deleted
   * @return the number of references released
   */
  int beforeOwnerShipsDelete(@NotNull UUID ownerId);

  /**
   * Counts the given ships a mission unit carries, for a preview of what their leaving would
   * release (REQ-HANGAR-037); it reads and changes nothing.
   *
   * @param shipIds the ships asked about
   * @return how many of them at least one mission unit carries
   */
  int countAssigned(@NotNull Collection<UUID> shipIds);
}
