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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The private notes of one loadout for a client that may read them (REQ-LXCH-007).
 *
 * @param loadoutId the loadout
 * @param notes the notes by slot, those whose slot is gone included
 */
public record ExchangeLoadoutNoteListDto(
    @NotNull String loadoutId, @NotNull @Unmodifiable List<Note> notes) {

  /**
   * One note.
   *
   * @param noteId the note
   * @param slot the slot's path
   * @param text the note
   * @param version the counter of the note
   * @param slotGone whether the ship has no such slot at present, always so for a dormant loadout
   */
  public record Note(
      @NotNull String noteId,
      @NotNull String slot,
      @NotNull String text,
      long version,
      boolean slotGone) {

    /**
     * Names the note without its text, so no log or error message carries it.
     *
     * @return the text form without the text
     */
    @Override
    public @NotNull String toString() {
      return "Note[noteId=" + noteId + ", version=" + version + "]";
    }
  }
}
