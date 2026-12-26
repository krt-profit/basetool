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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Writes the first note of a slot (REQ-LOADOUT-009); the backend checks the bounds.
 *
 * @param slot the slot's path
 * @param text the note
 */
@DtoMirror
public record LoadoutNoteCreateRequest(@Nullable String slot, @Nullable String text) {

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
