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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutShipTypes;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLockWait;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipsBusyException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The ships of a member as the loadout writes and reads reach them; another member's ship reads as
 * missing.
 *
 * <p>A write locks the ship's row before anything of its loadouts, so writes of one ship queue and
 * a write waits for the ship's deletion instead of deadlocking with it. It waits a bounded time and
 * is then refused with {@link ShipsBusyException} (REQ-HANGAR-036).
 */
@Component
@RequiredArgsConstructor
class LoadoutShips {

  static final String SHIP_NOT_FOUND = "Ship not found";

  private final ShipRepository ships;
  private final LoadoutRepository loadouts;
  private final LoadoutShipTypes shipTypes;
  private final ShipLockWait lockWait;

  /**
   * Reads a ship of the member.
   *
   * @param userId the member
   * @param shipId the ship
   * @return the ship
   * @throws NotFoundException when the member has no such ship
   */
  @NotNull
  Ship held(@NotNull UUID userId, @NotNull UUID shipId) {
    return Entities.require(ships.findHeldBy(shipId, userId), SHIP_NOT_FOUND);
  }

  /**
   * Reads the ship of a loadout whoever holds it, for a reader its share code admits.
   *
   * @param loadout the loadout
   * @return the ship, or nothing when it is gone
   */
  @NotNull
  Optional<Ship> shared(@NotNull Loadout loadout) {
    return ships.findById(loadout.getShipId());
  }

  /**
   * Reads a ship of the member for something a dormant loadout refuses.
   *
   * @param userId the member
   * @param shipId the ship
   * @return the ship
   * @throws NotFoundException when the member has no such ship
   * @throws LoadoutRefusedException when the ship's type carries no loadouts
   */
  @NotNull
  Ship heldCarrying(@NotNull UUID userId, @NotNull UUID shipId) {
    return requireCarrying(held(userId, shipId));
  }

  /**
   * Locks a ship of the member.
   *
   * @param userId the member
   * @param shipId the ship
   * @return the locked ship
   * @throws NotFoundException when the member has no such ship
   */
  @NotNull
  Ship lock(@NotNull UUID userId, @NotNull UUID shipId) {
    return Entities.require(
        lockWait.bounded(() -> ships.lockHeldBy(shipId, userId)), SHIP_NOT_FOUND);
  }

  /**
   * Locks a ship of the member for a write that a dormant loadout refuses.
   *
   * @param userId the member
   * @param shipId the ship
   * @return the locked ship
   * @throws NotFoundException when the member has no such ship
   * @throws LoadoutRefusedException when the ship's type carries no loadouts
   */
  @NotNull
  Ship lockCarrying(@NotNull UUID userId, @NotNull UUID shipId) {
    return requireCarrying(lock(userId, shipId));
  }

  /**
   * Locks the ship of one of the member's loadouts.
   *
   * @param userId the member
   * @param loadoutId the loadout
   * @return the locked ship
   * @throws NotFoundException when no ship of the member has such a loadout; the answer does not
   *     tell whether another member's has
   */
  @NotNull
  Ship lockOf(@NotNull UUID userId, @NotNull UUID loadoutId) {
    return Entities.require(
        lockWait.bounded(() -> loadouts.lockShipOf(loadoutId, userId)),
        LoadoutService.LOADOUT_NOT_FOUND);
  }

  /**
   * Locks the ship of a loadout whoever holds it, for an administrator.
   *
   * @param loadoutId the loadout
   * @return the locked ship
   * @throws NotFoundException when there is no such loadout
   */
  @NotNull
  Ship lockOfAnyone(@NotNull UUID loadoutId) {
    return Entities.require(
        lockWait.bounded(() -> loadouts.lockShipOf(loadoutId)), LoadoutService.LOADOUT_NOT_FOUND);
  }

  /**
   * Locks the ship of one of the member's loadouts for a write that a dormant loadout refuses.
   *
   * @param userId the member
   * @param loadoutId the loadout
   * @return the locked ship
   * @throws NotFoundException when no ship of the member has such a loadout
   * @throws LoadoutRefusedException when the ship's type carries no loadouts
   */
  @NotNull
  Ship lockCarryingOf(@NotNull UUID userId, @NotNull UUID loadoutId) {
    return requireCarrying(lockOf(userId, loadoutId));
  }

  /**
   * Refuses a ship whose loadouts are dormant.
   *
   * @param ship the ship
   * @return the ship
   * @throws LoadoutRefusedException when the ship's type carries no loadouts
   */
  @NotNull
  private Ship requireCarrying(@NotNull Ship ship) {
    if (!carriesLoadouts(ship)) {
      throw new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_SHIP_TYPE_CARRIES_NONE);
    }
    return ship;
  }

  /**
   * Tells whether a ship's type carries loadouts at present (REQ-LOADOUT-014).
   *
   * @param ship the ship
   * @return {@code false} when its loadouts are dormant
   */
  boolean carriesLoadouts(@NotNull Ship ship) {
    return shipTypes.carriesLoadouts(ship.getShipType());
  }
}
