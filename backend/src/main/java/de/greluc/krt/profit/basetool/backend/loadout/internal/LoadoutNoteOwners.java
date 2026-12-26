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

import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNoteRepository.NoteOwner;
import de.greluc.krt.profit.basetool.backend.platform.api.WithheldMentionOwners;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Names the owner of a private note the person search found (REQ-LOADOUT-051). */
@Component
@RequiredArgsConstructor
class LoadoutNoteOwners implements WithheldMentionOwners {

  private final LoadoutNoteRepository notes;

  @Override
  public @NotNull String table() {
    return LoadoutMentionSource.NOTE_TABLE;
  }

  @Override
  public @NotNull Map<UUID, UUID> ownersOf(@NotNull Collection<UUID> rowIds) {
    return notes.findOwners(rowIds).stream()
        .collect(Collectors.toUnmodifiableMap(NoteOwner::getNoteId, NoteOwner::getOwnerId));
  }
}
