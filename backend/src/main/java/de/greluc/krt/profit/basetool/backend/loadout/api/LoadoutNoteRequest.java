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
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Write DTO that changes a private note (REQ-LOADOUT-009). The text is stripped.
 *
 * @param text the note, 1 to 2000 characters
 * @param version the counter of the note the caller last saw; a stale one is a 409
 */
public record LoadoutNoteRequest(
    @NotBlank @Size(max = LoadoutLimits.MAX_NOTE) String text, @NotNull @Min(0) Long version) {

  /** Strips and composes the text. */
  public LoadoutNoteRequest {
    text = StringNormalization.stripAndCompose(text);
  }

  /**
   * Names the counter only, so no log or error message carries the text.
   *
   * @return the text form without the note
   */
  @Override
  public String toString() {
    return "LoadoutNoteRequest[version=" + version + "]";
  }
}
