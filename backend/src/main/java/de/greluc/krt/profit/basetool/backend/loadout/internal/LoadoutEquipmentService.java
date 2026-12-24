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

import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredGameItemException;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and saves what a member's loadout sets: its slots and its paint, behind one counter
 * (REQ-LOADOUT-003, REQ-LOADOUT-011, REQ-LOADOUT-013, REQ-LOADOUT-015).
 */
@Service
@RequiredArgsConstructor
public class LoadoutEquipmentService {

  private final LoadoutRepository loadouts;
  private final LoadoutShips ships;
  private final LoadoutEquipmentStore store;
  private final LoadoutEquipmentRules rules;
  private final LoadoutProvenanceRules provenance;
  private final LoadoutEquipmentWriter writer;

  /**
   * Reads what one of the member's loadouts sets, a dormant one included.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @return the slots the member set, the paint and the counter
   * @throws NotFoundException when no ship of the member has such a loadout
   */
  @Transactional(readOnly = true)
  public @NotNull LoadoutEquipmentDto view(@NotNull UUID userId, @NotNull UUID loadoutId) {
    Loadout loadout =
        Entities.require(loadouts.findHeldBy(loadoutId, userId), LoadoutService.LOADOUT_NOT_FOUND);
    return LoadoutDtos.equipment(loadout, store.of(loadout));
  }

  /**
   * Replaces what a loadout sets. Only new and changed entries are judged; a save that changes
   * nothing writes and records nothing.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param request every slot the member sets, the paint and the counter the caller last saw
   * @return what the loadout sets after the save
   * @throws NotFoundException when no ship of the member has such a loadout, or the catalogue no
   *     such item
   * @throws BadRequestException when two entries name the same slot
   * @throws RetiredGameItemException when a changed entry or paint names a retired item
   * @throws LoadoutRefusedException when the loadout is dormant, or a changed entry or paint breaks
   *     a rule
   * @throws ObjectOptimisticLockingFailureException when the counter is stale
   */
  @Transactional
  public @NotNull LoadoutEquipmentDto save(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutEquipmentRequest request) {
    final Ship ship = ships.lockCarryingOf(userId, loadoutId);
    Loadout loadout =
        Entities.require(loadouts.findById(loadoutId), LoadoutService.LOADOUT_NOT_FOUND);
    long seen = request.equipmentVersion();
    OptimisticLock.checkRequired(loadout.getEquipmentVersion(), seen, Loadout.class, loadoutId);
    LoadoutEquipment stored = store.of(loadout);
    LoadoutEquipment wanted = provenance.completed(stored, LoadoutRequests.equipment(request));
    LoadoutEquipmentChange asked = LoadoutEquipmentChange.between(stored, wanted);
    if (asked.isEmpty()) {
      return LoadoutDtos.equipment(loadout, stored);
    }
    LoadoutEquipmentChange change = rules.checked(ship.getShipType().getId(), wanted, asked);
    return writer.write(userId, ship, loadoutId, seen, change);
  }
}
