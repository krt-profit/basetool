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
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNotesDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
public class LoadoutNoteService implements LoadoutNoteCommands {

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
  @Override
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
   * @throws LoadoutRefusedException when the text is out of bounds, the loadout is dormant or the
   *     path is no slot a member can set
   * @throws ObjectOptimisticLockingFailureException when the slot has a note the caller did not see
   */
  @Override
  @Transactional
  public @NotNull LoadoutNoteDto create(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutNoteCreateRequest request) {
    LoadoutLimitChecks.requireNote(request.text());
    Ship ship = ships.lockCarryingOf(userId, loadoutId);
    ResolvedSlot slot = settable(request.slot(), slots(ship, loadout(loadoutId)));
    noteOn(loadoutId, slot.path())
        .ifPresent(other -> {
          throw new ObjectOptimisticLockingFailureException(LoadoutNote.class, other.getId());
        });
    return LoadoutDtos.note(store.add(loadoutId, slot.path(), request.text()), false);
  }

  /**
   * Moves a note whose slot is gone to a slot without one (REQ-LOADOUT-018).
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param noteId the note
   * @param request the slot and the counter the caller last saw
   * @return the note on its new slot
   * @throws NotFoundException when no ship of the member has such a loadout, or the loadout no such
   *     note
   * @throws LoadoutRefusedException when the loadout is dormant, the note has a slot, the path is
   *     no slot a member can set, or that slot has a note
   * @throws ObjectOptimisticLockingFailureException when the counter is stale
   */
  @Override
  @Transactional
  public @NotNull LoadoutNoteDto move(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull UUID noteId,
      @NotNull LoadoutNoteMoveRequest request) {
    LoadoutLimitChecks.requireVersion(request.version());
    Ship ship = ships.lockCarryingOf(userId, loadoutId);
    LoadoutNote note = seen(loadoutId, noteId, request.version());
    Map<String, ResolvedSlot> slots = slots(ship, loadout(loadoutId));
    if (slots.containsKey(SlotEntry.key(note.getSlotPath()))) {
      throw new LoadoutRefusedException(
          LoadoutProblemCode.LOADOUT_NOTE_HAS_SLOT, List.of(note.getSlotPath()));
    }
    String target = settable(request.slot(), slots).path();
    if (noteOn(loadoutId, target).isPresent()) {
      throw new LoadoutRefusedException(
          LoadoutProblemCode.LOADOUT_TARGET_OCCUPIED, List.of(target));
    }
    note.setSlotPath(target);
    return LoadoutDtos.note(notes.saveAndFlush(note), false);
  }

  private static @NotNull ResolvedSlot settable(
      @NotNull String path, @NotNull Map<String, ResolvedSlot> slots) {
    ResolvedSlot slot = slots.get(SlotEntry.key(path));
    if (slot == null) {
      throw new LoadoutRefusedException(
          LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE, List.of(path));
    }
    return slot;
  }

  private @NotNull Optional<LoadoutNote> noteOn(@NotNull UUID loadoutId, @NotNull String path) {
    String key = SlotEntry.key(path);
    return notes.findByLoadoutIdOrderBySlotPath(loadoutId).stream()
        .filter(note -> SlotEntry.key(note.getSlotPath()).equals(key))
        .findFirst();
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
   * @throws LoadoutRefusedException when the text is out of bounds, the counter is missing or the
   *     loadout is dormant
   * @throws ObjectOptimisticLockingFailureException when the counter is stale
   */
  @Override
  @Transactional
  public @NotNull LoadoutNoteDto change(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull UUID noteId,
      @NotNull LoadoutNoteRequest request) {
    LoadoutLimitChecks.requireVersion(request.version());
    LoadoutLimitChecks.requireNote(request.text());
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
  @Override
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
    return LoadoutDtos.note(note, !slots.containsKey(SlotEntry.key(note.getSlotPath())));
  }
}
