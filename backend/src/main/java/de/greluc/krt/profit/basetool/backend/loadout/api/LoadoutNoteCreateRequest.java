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

import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jetbrains.annotations.NotNull;

/**
 * Write DTO of a new private note (REQ-LOADOUT-009). The text is stripped.
 *
 * @param slot the slot's path, compared ignoring case
 * @param text the note, 1 to 2000 characters
 */
public record LoadoutNoteCreateRequest(
    @NotBlank @Size(max = LoadoutLimits.MAX_SLOT_PATH) String slot,
    @NotBlank @Size(max = LoadoutLimits.MAX_NOTE) String text) {

  /** Strips and composes the text. */
  public LoadoutNoteCreateRequest {
    text = StringNormalization.stripAndCompose(text);
  }

  /**
   * Names the slot only, so no log or error message carries the text.
   *
   * @return the text form without the note
   */
  @Override
  public @NotNull String toString() {
    return "LoadoutNoteCreateRequest[slot=" + slot + "]";
  }
}
