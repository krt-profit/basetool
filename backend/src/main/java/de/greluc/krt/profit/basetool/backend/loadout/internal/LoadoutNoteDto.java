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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A private note as its owner reads it (REQ-LOADOUT-009).
 *
 * @param id the note
 * @param slot the slot's path
 * @param text the note
 * @param version the counter of the note, echoed when it is changed or deleted
 * @param withoutSlot whether the ship has no such slot at present
 */
public record LoadoutNoteDto(
    @NotNull UUID id,
    @NotNull String slot,
    @NotNull String text,
    long version,
    boolean withoutSlot) {

  /**
   * Maps a note.
   *
   * @param note the note
   * @param withoutSlot whether the ship has no such slot at present
   * @return the DTO
   */
  static @NotNull LoadoutNoteDto of(@NotNull LoadoutNote note, boolean withoutSlot) {
    return new LoadoutNoteDto(
        note.getId(), note.getSlotPath(), note.getText(), note.getVersion(), withoutSlot);
  }

  /**
   * Names the note without its text, so no log or error message carries it.
   *
   * @return the text form without the note's text
   */
  @Override
  public @NotNull String toString() {
    return "LoadoutNoteDto[id="
        + id
        + ", slot="
        + slot
        + ", version="
        + version
        + ", withoutSlot="
        + withoutSlot
        + "]";
  }
}
