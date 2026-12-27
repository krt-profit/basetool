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

package de.greluc.krt.profit.basetool.frontend.loadout.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteMoveRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNotesDto;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of the private notes of the caller's loadouts (REQ-LOADOUT-009). A read or
 * write answers {@code null} when the backend sent no body.
 */
@Service
@RequiredArgsConstructor
public class LoadoutNoteBackendClient {

  private static final String NOTES = "/api/v1/loadouts/{loadoutId}/notes";
  private static final String NOTE = NOTES + "/{noteId}";

  private final BackendApiClient backendApiClient;

  /**
   * Reads the notes of a loadout.
   *
   * @param loadoutId the loadout
   * @return its notes
   */
  public @Nullable LoadoutNotesDto notes(@NotNull UUID loadoutId) {
    return backendApiClient.get(NOTES, LoadoutNotesDto.class, loadoutId);
  }

  /**
   * Writes the first note of a slot.
   *
   * @param loadoutId the loadout
   * @param request the slot and the text
   * @return the stored note
   */
  public @Nullable LoadoutNoteDto create(
      @NotNull UUID loadoutId, @NotNull LoadoutNoteCreateRequest request) {
    return backendApiClient.post(NOTES, request, LoadoutNoteDto.class, loadoutId);
  }

  /**
   * Changes the text of a note.
   *
   * @param loadoutId the loadout
   * @param noteId the note
   * @param request the text and the counter last read
   * @return the changed note
   */
  public @Nullable LoadoutNoteDto change(
      @NotNull UUID loadoutId, @NotNull UUID noteId, @NotNull LoadoutNoteRequest request) {
    return backendApiClient.put(NOTE, request, LoadoutNoteDto.class, loadoutId, noteId);
  }

  /**
   * Moves a note whose slot is gone.
   *
   * @param loadoutId the loadout
   * @param noteId the note
   * @param request the new slot and the counter last read
   * @return the moved note
   */
  public @Nullable LoadoutNoteDto move(
      @NotNull UUID loadoutId, @NotNull UUID noteId, @NotNull LoadoutNoteMoveRequest request) {
    return backendApiClient.put(NOTE + "/slot", request, LoadoutNoteDto.class, loadoutId, noteId);
  }

  /**
   * Deletes a note.
   *
   * @param loadoutId the loadout
   * @param noteId the note
   * @param version the counter last read
   */
  public void delete(@NotNull UUID loadoutId, @NotNull UUID noteId, long version) {
    backendApiClient.delete(NOTE + "?version={version}", Void.class, loadoutId, noteId, version);
  }
}
