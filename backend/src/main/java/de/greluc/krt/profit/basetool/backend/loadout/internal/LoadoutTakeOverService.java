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

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutTakeOverProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutTakeOverRefusedException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Copies a shared loadout onto an own ship of the same type, all of it or nothing
 * (REQ-LOADOUT-039). How the owner got a part is not copied.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class LoadoutTakeOverService {

  private final SharedLoadoutOpening opening;
  private final LoadoutShips ships;
  private final LoadoutRepository loadouts;
  private final LoadoutEquipmentStore store;
  private final LoadoutItemHold itemHold;
  private final ShipLoadoutReader reader;
  private final LoadoutService service;

  /**
   * Lists the member's ships of a type.
   *
   * @param memberId the member's {@code app_user.id}
   * @param shipTypeId the ship type of the share
   * @return the ships by name, those that hold no further loadout marked
   */
  @Transactional(readOnly = true)
  public @NotNull List<TakeOverShipDto> ships(@NotNull UUID memberId, @NotNull UUID shipTypeId) {
    return loadouts.findTakeOverShips(memberId, shipTypeId);
  }

  /**
   * Takes a shared loadout over as it is at this moment.
   *
   * @param memberId the member's {@code app_user.id}
   * @param request the code, which costs one lookup, the ship and the name
   * @return the new loadout, which is neither active nor shared
   * @throws NotFoundException when the code opens no loadout or the member has no such ship
   * @throws LoadoutTakeOverRefusedException when the ship is of another type or the share is stale
   * @throws LoadoutRefusedException when the ship's type carries no loadouts or the ship holds ten
   * @throws ObjectOptimisticLockingFailureException when the owner saved it at the same moment
   */
  public @NotNull LoadoutDto takeOver(
      @NotNull UUID memberId, @NotNull LoadoutTakeOverRequest request) {
    return takeOver(
        memberId, opening.open(request.code(), memberId), request.shipId(), request.name());
  }

  /**
   * Takes an opened loadout over as {@link #takeOver(UUID, LoadoutTakeOverRequest)} does.
   *
   * @param memberId the member's {@code app_user.id}
   * @param shared the opened loadout
   * @param shipId the member's ship
   * @param name the new loadout's name; a taken one gets a number
   * @return the new loadout
   */
  @NotNull
  LoadoutDto takeOver(
      @NotNull UUID memberId,
      @NotNull SharedLoadout shared,
      @NotNull UUID shipId,
      @NotNull String name) {
    Ship ship = ships.lockCarrying(memberId, shipId);
    if (!ship.getShipType().getId().equals(shared.ship().getShipType().getId())) {
      throw new LoadoutTakeOverRefusedException(
          LoadoutTakeOverProblemCode.LOADOUT_SHARE_OF_OTHER_SHIP_TYPE);
    }
    LoadoutEquipment equipment = consistent(shared.loadout()).withoutProvenance();
    itemHold.holdAll(equipment.itemIds(), shared.loadout().getId());
    if (reader.read(ship.getShipType(), equipment).resolved().stale()) {
      throw new LoadoutTakeOverRefusedException(LoadoutTakeOverProblemCode.LOADOUT_SHARE_STALE);
    }
    return service.takeOver(
        ship,
        name,
        new LoadoutContent(
            equipment, shared.loadout().getBuildVersion(), LoadoutOrigin.TAKEN_OVER));
  }

  /**
   * Reads what a loadout of another member sets, whose ship is not locked. Its parts are read with
   * several queries, so a counter that moved meanwhile refuses the mixture.
   *
   * @param loadout the loadout
   * @return everything it sets at one moment
   */
  private @NotNull LoadoutEquipment consistent(@NotNull Loadout loadout) {
    LoadoutEquipment read = store.of(loadout);
    Optional<Long> now = loadouts.findEquipmentVersion(loadout.getId());
    if (now.filter(version -> version == loadout.getEquipmentVersion()).isEmpty()) {
      throw new ObjectOptimisticLockingFailureException(Loadout.class, loadout.getId());
    }
    return read;
  }
}
