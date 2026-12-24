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

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes the rows of private notes for a caller that has locked the ship (REQ-LOADOUT-009). */
@Component
@RequiredArgsConstructor
class LoadoutNoteStore {

  private final LoadoutNoteRepository notes;

  /**
   * Stores a new note.
   *
   * @param loadoutId the loadout, which has none on the slot
   * @param slot the slot's path
   * @param text the note
   * @return the stored note
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull LoadoutNote add(
      @NotNull UUID loadoutId, @NotNull String slot, @NotNull String text) {
    return notes.saveAndFlush(note(loadoutId, slot, text));
  }

  /**
   * Copies the notes of a loadout into a new one.
   *
   * @param sourceId the loadout to copy
   * @param targetId the new loadout, which has none
   * @return how many notes were copied
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public int copy(@NotNull UUID sourceId, @NotNull UUID targetId) {
    List<LoadoutNote> copies =
        notes.findByLoadoutIdOrderBySlotPath(sourceId).stream()
            .map(note -> note(targetId, note.getSlotPath(), note.getText()))
            .toList();
    return notes.saveAllAndFlush(copies).size();
  }

  /**
   * Moves the notes at and below a slot along with its entry. A note stays with an entry that
   * stayed, where the target has a note, and where it has no such slot.
   *
   * @param loadoutId the loadout
   * @param from the path the entry had
   * @param to the path it has now
   * @param staying the keys of the entries that stayed
   * @param slots the slots a note can stand on after the move, by key
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void relocate(
      @NotNull UUID loadoutId,
      @NotNull String from,
      @NotNull String to,
      @NotNull Set<String> staying,
      @NotNull Map<String, ResolvedSlot> slots) {
    List<LoadoutNote> stored = notes.findByLoadoutIdOrderBySlotPath(loadoutId);
    Set<String> taken =
        stored.stream().map(note -> SlotEntry.key(note.getSlotPath())).collect(Collectors.toSet());
    for (LoadoutNote note : stored) {
      String key = SlotEntry.key(note.getSlotPath());
      if (!SlotEntry.atOrBelow(key, SlotEntry.key(from)) || staying.contains(key)) {
        continue;
      }
      String target = SlotEntry.key(SlotEntry.relocated(note.getSlotPath(), from, to));
      if (slots.containsKey(target) && !taken.contains(target)) {
        note.setSlotPath(slots.get(target).path());
      }
    }
    notes.saveAllAndFlush(stored);
  }

  /**
   * Builds a new note.
   *
   * @param loadoutId the loadout
   * @param slot the slot's path
   * @param text the note
   * @return the unsaved note
   */
  private static @NotNull LoadoutNote note(
      @NotNull UUID loadoutId, @NotNull String slot, @NotNull String text) {
    LoadoutNote note = new LoadoutNote();
    note.setLoadoutId(loadoutId);
    note.setSlotPath(slot);
    note.setText(text);
    return note;
  }
}
