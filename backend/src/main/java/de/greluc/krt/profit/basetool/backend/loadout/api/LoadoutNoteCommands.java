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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Reads and writes the private notes of a member's loadouts, for the web and for other modules
 * whose caller has the right to them (REQ-LOADOUT-009). Nothing else tells that a note exists, and
 * no write leaves an audit row.
 *
 * <p>A loadout or note the member does not have is a {@link
 * de.greluc.krt.profit.basetool.backend.kernel.NotFoundException}, a rule or limit that is broken a
 * {@link LoadoutRefusedException}, and a stale counter an {@link
 * org.springframework.orm.ObjectOptimisticLockingFailureException}.
 */
public interface LoadoutNoteCommands {

  /**
   * Lists the notes of one of the member's loadouts.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @return its notes, those whose slot is gone included
   */
  @NotNull
  LoadoutNotesDto view(@NotNull UUID userId, @NotNull UUID loadoutId);

  /**
   * Writes the first note of a slot.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param request the slot and the text
   * @return the stored note
   */
  @NotNull
  LoadoutNoteDto create(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutNoteCreateRequest request);

  /**
   * Changes the text of a note, one without a slot included.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param noteId the note
   * @param request the text and the counter the caller last saw
   * @return the note after the change
   */
  @NotNull
  LoadoutNoteDto change(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull UUID noteId,
      @NotNull LoadoutNoteRequest request);

  /**
   * Moves a note whose slot is gone to a slot without one (REQ-LOADOUT-018).
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param noteId the note
   * @param request the slot and the counter the caller last saw
   * @return the note on its new slot
   */
  @NotNull
  LoadoutNoteDto move(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull UUID noteId,
      @NotNull LoadoutNoteMoveRequest request);

  /**
   * Deletes a note, one without a slot included.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param noteId the note
   * @param version the counter the caller last saw
   */
  void delete(@NotNull UUID userId, @NotNull UUID loadoutId, @NotNull UUID noteId, long version);
}
