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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNotesDto;
import java.util.Collections;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The one way to the private notes: it holds their limits and opens the transaction. */
@Service
@RequiredArgsConstructor
@Transactional
class LoadoutNoteCommandService implements LoadoutNoteCommands {

  private final LoadoutNoteService notes;

  @Override
  @Transactional(readOnly = true)
  public @NotNull LoadoutNotesDto view(@NotNull UUID userId, @NotNull UUID loadoutId) {
    return notes.view(userId, loadoutId);
  }

  @Override
  public @NotNull LoadoutNoteDto create(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutNoteCreateRequest request) {
    LoadoutLimitChecks.requireSlots(Collections.singletonList(request.slot()));
    LoadoutLimitChecks.requireNote(request.text());
    return notes.create(userId, loadoutId, request);
  }

  @Override
  public @NotNull LoadoutNoteDto change(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull UUID noteId,
      @NotNull LoadoutNoteRequest request) {
    LoadoutLimitChecks.requireVersion(request.version());
    LoadoutLimitChecks.requireNote(request.text());
    return notes.change(userId, loadoutId, noteId, request);
  }

  @Override
  public @NotNull LoadoutNoteDto move(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull UUID noteId,
      @NotNull LoadoutNoteMoveRequest request) {
    LoadoutLimitChecks.requireVersion(request.version());
    LoadoutLimitChecks.requireSlots(Collections.singletonList(request.slot()));
    return notes.move(userId, loadoutId, noteId, request);
  }

  @Override
  public void delete(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull UUID noteId, long version) {
    LoadoutLimitChecks.requireVersion(version);
    notes.delete(userId, loadoutId, noteId, version);
  }
}
