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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;

/**
 * Moves an entry with its origin, its note and everything below it to another slot of the same
 * loadout (REQ-LOADOUT-018). The weapon assignment stays with its slot. It runs in the transaction
 * of its caller and decides everything before it writes.
 */
@Service
@RequiredArgsConstructor
public class LoadoutMoveService {

  private final LoadoutRepository loadouts;
  private final LoadoutShips ships;
  private final LoadoutEquipmentStore store;
  private final LoadoutEquipmentRules rules;
  private final LoadoutEquipmentWriter writer;
  private final LoadoutNoteStore noteStore;
  private final LoadoutNoteService notes;

  /**
   * Moves an entry. What does not fit below the target stays where it was; a note at the target
   * stays, and the moved entry's note then stays at its old slot.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param request the two slots, the confirmation and the counter the caller last saw
   * @param access whether the answer tells of the notes
   * @return the loadout after the move, with the entries that stayed
   * @throws NotFoundException when no ship of the member has such a loadout, or the slot no entry
   * @throws LoadoutRefusedException when the loadout is dormant, the entry's part is retired, the
   *     target is no slot a member can set or refuses the part, or holds entries the member did not
   *     confirm to replace
   * @throws ObjectOptimisticLockingFailureException when the counter is stale
   */
  public @NotNull LoadoutMoveDto move(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull LoadoutMoveRequest request,
      @NotNull NotesAccess access) {
    final Ship ship = ships.lockCarryingOf(userId, loadoutId);
    Loadout loadout =
        Entities.require(loadouts.findById(loadoutId), LoadoutService.LOADOUT_NOT_FOUND);
    long seen = request.equipmentVersion();
    OptimisticLock.checkRequired(loadout.getEquipmentVersion(), seen, Loadout.class, loadoutId);
    LoadoutEquipment stored = store.of(loadout);
    SlotEntry root = stored.entries().get(SlotEntry.key(request.from()));
    if (root == null) {
      throw new NotFoundException("Loadout entry not found");
    }
    List<SlotEntry> moving = entriesAt(root.key(), stored);
    List<SlotEntry> others = others(moving, SlotEntry.key(request.to()), stored, request.replace());

    List<SlotEntry> candidates = new ArrayList<>(others);
    moving.forEach(entry -> candidates.add(relocated(entry, root, request.to())));
    LoadoutEquipment candidate =
        LoadoutEquipment.of(candidates, stored.assignments().values(), stored.paintItemId());
    UUID shipTypeId = ship.getShipType().getId();
    LoadoutCatalogue catalogue = rules.catalogueOf(shipTypeId, candidate);
    ResolvedLoadout resolved = LoadoutResolver.resolve(shipTypeId, candidate, catalogue);
    LoadoutEquipmentRules.fitting(List.of(relocated(root, root, request.to())), resolved);

    Map<String, PlacedEntry> placed = resolved.placedByKey();
    List<SlotEntry> wanted = new ArrayList<>(others);
    List<SlotEntry> stayed = new ArrayList<>();
    for (SlotEntry entry : moving) {
      PlacedEntry place = placed.get(relocated(entry, root, request.to()).key());
      if (place == null || place.judged().stale()) {
        stayed.add(entry);
      } else {
        wanted.add(place.spelled());
      }
    }
    wanted.addAll(stayed);
    LoadoutEquipmentChange change =
        LoadoutEquipmentChange.between(
            stored,
            LoadoutEquipment.of(wanted, stored.assignments().values(), stored.paintItemId()));
    LoadoutEquipmentDto written =
        change.isEmpty()
            ? LoadoutDtos.equipment(loadout, stored)
            : writer.write(userId, ship, loadoutId, seen, change);
    Set<String> staying = stayed.stream().map(SlotEntry::key).collect(Collectors.toSet());
    noteStore.relocate(loadoutId, root.slot(), request.to(), staying, resolved.settableSlots());
    return new LoadoutMoveDto(
        written,
        stayed.stream().map(entry -> entry.named(catalogue)).toList(),
        access == NotesAccess.GRANTED ? notes.view(userId, loadoutId) : null);
  }

  /**
   * Lists the entries a move leaves alone.
   *
   * @param moving the entries that move
   * @param toKey the key of the target
   * @param stored the stored equipment
   * @param replace whether the member confirmed that the entries at the target go
   * @return the entries beside the source and the target
   * @throws LoadoutRefusedException when the target holds entries and the member did not confirm
   */
  private static @NotNull List<SlotEntry> others(
      @NotNull List<SlotEntry> moving,
      @NotNull String toKey,
      @NotNull LoadoutEquipment stored,
      boolean replace) {
    List<SlotEntry> replaced = new ArrayList<>(entriesAt(toKey, stored));
    replaced.removeAll(moving);
    if (!replaced.isEmpty() && !replace) {
      throw new LoadoutRefusedException(
          LoadoutProblemCode.LOADOUT_TARGET_OCCUPIED,
          replaced.stream().map(SlotEntry::slot).toList());
    }
    List<SlotEntry> others = new ArrayList<>(stored.entries().values());
    others.removeAll(moving);
    others.removeAll(replaced);
    return others;
  }

  private static @NotNull List<SlotEntry> entriesAt(
      @NotNull String key, @NotNull LoadoutEquipment stored) {
    return stored.entries().values().stream()
        .filter(entry -> SlotEntry.atOrBelow(entry.key(), key))
        .toList();
  }

  private static @NotNull SlotEntry relocated(
      @NotNull SlotEntry entry, @NotNull SlotEntry root, @NotNull String to) {
    return entry.spelled(SlotEntry.relocated(entry.slot(), root.slot(), to));
  }
}
