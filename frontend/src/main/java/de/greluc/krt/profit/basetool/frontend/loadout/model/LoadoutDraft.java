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

import org.jetbrains.annotations.NotNull;

/**
 * What the editor holds between two requests: the state it started from and the state with the
 * member's changes (REQ-LOADOUT-032).
 *
 * @param equipmentVersion the counter of the saved state
 * @param saved what the loadout sets as the editor last read it
 * @param current what it sets with the changes that are not saved
 */
public record LoadoutDraft(
    long equipmentVersion,
    @NotNull LoadoutPreviewRequest saved,
    @NotNull LoadoutPreviewRequest current) {

  /**
   * Returns the draft with another current state.
   *
   * @param changed the state with the member's changes
   * @return the draft on the same saved state
   */
  public @NotNull LoadoutDraft with(@NotNull LoadoutPreviewRequest changed) {
    return new LoadoutDraft(equipmentVersion, saved, changed);
  }
}
