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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogueReader;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and writes the private notes on the slots of a member's own loadouts, each behind its own
 * counter (REQ-LOADOUT-009). A write leaves no audit row, since the row would tell an admin that
 * the note exists (REQ-LOADOUT-046).
 */
@Service
@RequiredArgsConstructor
public class LoadoutNoteService {

  private static final String NOTE_NOT_FOUND = "Loadout note not found";

  private final LoadoutRepository loadouts;
  private final LoadoutNoteRepository notes;
  private final LoadoutNoteStore store;
  private final LoadoutShips ships;
  private final LoadoutEquipmentStore equipment;
  private final LoadoutCatalogueReader catalogueReader;

  /**
   * Lists the notes of one of the member's loadouts.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @return its notes; every note of a dormant loadout is without a slot
   * @throws NotFoundException when no ship of the member has such a loadout
   */
  @Transactional(readOnly = true)
  public @NotNull LoadoutNotesDto view(@NotNull UUID userId, @NotNull UUID loadoutId) {
    Loadout loadout =
        Entities.require(loadouts.findHeldBy(loadoutId, userId), LoadoutService.LOADOUT_NOT_FOUND);
    List<LoadoutNote> found = notes.findByLoadoutIdOrderBySlotPath(loadoutId);
    if (found.isEmpty()) {
      return new LoadoutNotesDto(loadoutId, List.of());
    }
    Map<String, ResolvedSlot> slots = slots(ships.held(userId, loadout.getShipId()), loadout);
    return new LoadoutNotesDto(loadoutId, found.stream().map(note -> dto(note, slots)).toList());
  }

  /**
   * Writes the first note of a slot.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param request the slot and the text
   * @return the stored note
   * @throws NotFoundException when no ship of the member has such a loadout
   * @throws LoadoutRefusedException when the loadout is dormant or the path is no slot a member can
   *     set
   * @throws ObjectOptimisticLockingFailureException when the slot has a note the caller did not see
   */
  @Transactional
  public @NotNull LoadoutNoteDto create(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutNoteCreateRequest request) {
    Ship ship = ships.lockCarryingOf(userId, loadoutId);
    ResolvedSlot slot = slots(ship, loadout(loadoutId)).get(SlotEntry.key(request.slot()));
    if (slot == null) {
      throw new LoadoutRefusedException(
          LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE, List.of(request.slot()));
    }
    String key = SlotEntry.key(slot.path());
    for (LoadoutNote other : notes.findByLoadoutIdOrderBySlotPath(loadoutId)) {
      if (SlotEntry.key(other.getSlotPath()).equals(key)) {
        throw new ObjectOptimisticLockingFailureException(LoadoutNote.class, other.getId());
      }
    }
    return LoadoutNoteDto.of(store.add(loadoutId, slot.path(), request.text()), false);
  }

  /**
   * Changes the text of a note, one without a slot included.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param noteId the note
   * @param request the text and the counter the caller last saw
   * @return the note after the change
   * @throws NotFoundException when no ship of the member has such a loadout, or the loadout no such
   *     note
   * @throws LoadoutRefusedException when the loadout is dormant
   * @throws ObjectOptimisticLockingFailureException when the counter is stale
   */
  @Transactional
  public @NotNull LoadoutNoteDto change(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull UUID noteId,
      @NotNull LoadoutNoteRequest request) {
    Ship ship = ships.lockCarryingOf(userId, loadoutId);
    LoadoutNote note = seen(loadoutId, noteId, request.version());
    note.setText(request.text());
    return dto(notes.saveAndFlush(note), slots(ship, loadout(loadoutId)));
  }

  /**
   * Deletes a note, one without a slot included.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param noteId the note
   * @param version the counter the caller last saw
   * @throws NotFoundException when no ship of the member has such a loadout, or the loadout no such
   *     note
   * @throws LoadoutRefusedException when the loadout is dormant
   * @throws ObjectOptimisticLockingFailureException when the counter is stale
   */
  @Transactional
  public void delete(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull UUID noteId, long version) {
    ships.lockCarryingOf(userId, loadoutId);
    notes.delete(seen(loadoutId, noteId, version));
  }

  /**
   * Finds a note of a locked ship's loadout that is as the caller last saw it.
   *
   * @param loadoutId the loadout
   * @param noteId the note
   * @param version the counter the caller last saw
   * @return the note
   */
  private @NotNull LoadoutNote seen(@NotNull UUID loadoutId, @NotNull UUID noteId, long version) {
    LoadoutNote note =
        Entities.require(notes.findByIdAndLoadoutId(noteId, loadoutId), NOTE_NOT_FOUND);
    OptimisticLock.checkRequired(note.getVersion(), version, LoadoutNote.class, noteId);
    return note;
  }

  /**
   * Reads a loadout of a locked ship.
   *
   * @param loadoutId the loadout
   * @return the loadout
   */
  private @NotNull Loadout loadout(@NotNull UUID loadoutId) {
    return Entities.require(loadouts.findById(loadoutId), LoadoutService.LOADOUT_NOT_FOUND);
  }

  /**
   * Lists the slots of a loadout a note can stand on.
   *
   * @param ship the ship
   * @param loadout its loadout
   * @return the slots by key; none for a dormant loadout
   */
  private @NotNull Map<String, ResolvedSlot> slots(@NotNull Ship ship, @NotNull Loadout loadout) {
    if (!ships.carriesLoadouts(ship)) {
      return Map.of();
    }
    UUID shipTypeId = ship.getShipType().getId();
    LoadoutEquipment set = equipment.of(loadout);
    return LoadoutResolver.resolve(
            shipTypeId, set, catalogueReader.read(Set.of(shipTypeId), set.itemIds()))
        .settableSlots();
  }

  private static @NotNull LoadoutNoteDto dto(
      @NotNull LoadoutNote note, @NotNull Map<String, ResolvedSlot> slots) {
    return LoadoutNoteDto.of(note, !slots.containsKey(SlotEntry.key(note.getSlotPath())));
  }
}
