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

import de.greluc.krt.profit.basetool.backend.kernel.CanonicalDigest;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesMark;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/** Marks the private notes of many loadouts with one query, without reading a text. */
@Component
@RequiredArgsConstructor
class LoadoutNoteMarks {

  private final LoadoutNoteRepository notes;

  /**
   * Computes the marks.
   *
   * @param loadoutIds the loadouts
   * @return one mark per loadout, those without a note included
   */
  @NotNull
  @Unmodifiable
  Map<UUID, NotesMark> of(@NotNull Collection<UUID> loadoutIds) {
    Map<UUID, List<NoteVersion>> versions =
        notes.readVersionsOf(loadoutIds).stream()
            .collect(Collectors.groupingBy(NoteVersion::loadoutId));
    return loadoutIds.stream()
        .collect(
            Collectors.toUnmodifiableMap(
                Function.identity(), id -> mark(versions.getOrDefault(id, List.of()))));
  }

  private static @NotNull NotesMark mark(@NotNull List<NoteVersion> notes) {
    List<Object> facts = new ArrayList<>();
    for (NoteVersion note : notes) {
      facts.add(note.noteId());
      facts.add(note.version());
    }
    return new NotesMark(notes.size(), HexFormat.of().formatHex(CanonicalDigest.of(facts)));
  }
}
