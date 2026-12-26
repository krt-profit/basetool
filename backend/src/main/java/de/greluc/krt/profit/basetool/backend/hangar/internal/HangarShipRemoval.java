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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.AccountMerge;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeaveCause;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutCount;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ObjLongConsumer;
import java.util.function.ToIntFunction;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The ordinary deletion path of ships: the ships first leave their missions through {@link
 * ShipLeavesMissionsObserver} with their cause, {@link ShipLeaveCause#DELETED} for a deleted ship
 * and {@link ShipLeaveCause#LOANER_ENDED} for a loaner the member no longer holds, so a mission
 * unit is released with its notice, then the ships go with their loadouts and the unit hangar
 * overviews refresh after the commit. A member who did not remove a ship themself hears of the
 * loadouts that went with it (REQ-LOADOUT-055). The caller records its own audit event.
 */
@Component
@RequiredArgsConstructor
class HangarShipRemoval {

  private final ShipLeavesMissionsObserver shipLeavesMissionsObserver;
  private final ShipLoadoutObserver shipLoadoutObserver;
  private final EntityManager entityManager;
  private final ShipRepository shipRepository;
  private final HangarUnitLiveSync unitLiveSync;
  private final LostLoadoutNotices lostLoadoutNotices;

  /**
   * Deletes the given ships inside the caller's transaction.
   *
   * @param ships the managed ships to delete
   * @param cause why they leave their mission units, a cause that leaves every unit
   * @param notice whether an owner hears of the loadouts that go
   * @return what the ships took along
   */
  @NotNull
  RemovedShips remove(
      @NotNull List<Ship> ships, @NotNull ShipLeaveCause cause, @NotNull LoadoutLossNotice notice) {
    return remove(
        ships,
        shipIds -> shipLeavesMissionsObserver.shipsLeave(shipIds, cause),
        (ship, loadouts) -> noteLoss(notice, ship, ship.getOwner().getId(), loadouts));
  }

  /**
   * Deletes the given ships of an account merge's source inside the merge's transaction, before the
   * merge moves the source's unit responsibilities: a unit the source is responsible for addresses
   * its gap notice to the target (REQ-HANGAR-041), and so does the notice of lost loadouts.
   *
   * @param ships the managed ships to delete
   * @param cause why they leave their mission units, a cause that leaves every unit
   * @param merge the account merge they leave in
   * @return what the ships took along
   */
  @NotNull
  RemovedShips remove(
      @NotNull List<Ship> ships, @NotNull ShipLeaveCause cause, @NotNull AccountMerge merge) {
    return remove(
        ships,
        shipIds -> shipLeavesMissionsObserver.shipsLeave(shipIds, cause, merge),
        (ship, loadouts) -> noteLoss(LoadoutLossNotice.ALWAYS, ship, merge.target(), loadouts));
  }

  /**
   * Lets the ships leave their missions, then deletes them.
   *
   * @param ships the managed ships to delete
   * @param leave releases the ships' mission units and returns how many it released
   * @param loss notes the number of loadouts one ship takes along
   * @return what the ships took along
   */
  @NotNull
  private RemovedShips remove(
      @NotNull List<Ship> ships,
      @NotNull ToIntFunction<List<UUID>> leave,
      @NotNull ObjLongConsumer<Ship> loss) {
    List<UUID> shipIds = ships.stream().map(Ship::getId).toList();
    final Map<UUID, ShipLoadoutCount> loadouts = shipLoadoutObserver.shipsLeave(shipIds);
    final int detached = leave.applyAsInt(shipIds);
    for (Ship ship : ships) {
      ShipLoadoutCount taken = loadouts.get(ship.getId());
      if (taken != null) {
        loss.accept(ship, taken.loadouts());
      }
    }
    entityManager.flush();
    shipRepository.deleteAll(ships);
    unitLiveSync.shipsChanged(ships.stream().map(Ship::getOwningOrgUnit).toList());
    return new RemovedShips(detached, ShipLoadoutCount.total(loadouts.values()));
  }

  private void noteLoss(
      @NotNull LoadoutLossNotice notice, @NotNull Ship ship, @NotNull UUID recipient, long lost) {
    lostLoadoutNotices.lost(
        notice, ship.getOwner().getId(), recipient, ship.getShipType().getName(), lost);
  }
}
