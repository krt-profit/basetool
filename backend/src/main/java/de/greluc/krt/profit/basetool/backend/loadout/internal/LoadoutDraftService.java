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
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDraft;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Creates a loadout together with what it sets (REQ-LXCH-006).
 *
 * <p>It runs in the transaction of {@link LoadoutCommandService} or {@link LoadoutBatchService},
 * which has checked the limits, and decides everything before it writes.
 */
@Component
@RequiredArgsConstructor
class LoadoutDraftService {

  /** The counter of slots and paint of a loadout nothing has changed yet. */
  private static final long UNCHANGED = 0L;

  private final LoadoutService loadouts;
  private final LoadoutShips ships;
  private final LoadoutProvenanceRules provenance;
  private final LoadoutEquipmentRules rules;
  private final LoadoutItemHold itemHold;
  private final LoadoutEquipmentWriter writer;

  /**
   * Creates a loadout with its slots, its paint and its weapon assignments; it is not active.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @param draft the loadout
   * @return the stored loadout
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the member has no
   *     such ship
   * @throws LoadoutRefusedException when the ship's type carries no loadouts, the ship holds ten,
   *     the name is taken, or a slot or the paint breaks a rule
   */
  @NotNull
  LoadoutDto create(@NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutDraft draft) {
    Ship ship = ships.lockCarrying(userId, shipId);
    LoadoutEquipment wanted =
        provenance.completed(
            LoadoutEquipment.NONE,
            LoadoutRequests.assembled(draft.entries(), draft.assignments(), draft.paintItemId()));
    LoadoutEquipmentChange asked = LoadoutEquipmentChange.between(LoadoutEquipment.NONE, wanted);
    if (asked.isEmpty()) {
      return loadouts.create(userId, shipId, draft.label());
    }
    LoadoutEquipmentChange change = rules.checked(ship.getShipType().getId(), wanted, asked);
    Set<UUID> items = change.writtenItems();
    if (!itemHold.hold(items).containsAll(items)) {
      throw new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_ITEM_RETIRED);
    }
    LoadoutDto created = loadouts.create(userId, shipId, draft.label());
    writer.write(userId, ship, created.id(), UNCHANGED, change);
    return created;
  }
}
