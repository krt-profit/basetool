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

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Who fires the top mount on a slot, read and written alike (REQ-LOADOUT-010).
 *
 * @param slot the slot's path, compared ignoring case
 * @param assignment who fires it
 */
public record SlotAssignmentDto(
    @NotBlank @Size(max = SlotEntry.MAX_PATH) String slot, @NotNull WeaponAssignment assignment) {

  /**
   * Maps a stored assignment.
   *
   * @param stored the assignment
   * @return the DTO
   */
  static @org.jetbrains.annotations.NotNull SlotAssignmentDto of(
      @org.jetbrains.annotations.NotNull SlotAssignment stored) {
    return new SlotAssignmentDto(stored.slot(), stored.assignment());
  }

  /**
   * Returns the assignment asked for.
   *
   * @return the assignment
   */
  @org.jetbrains.annotations.NotNull
  SlotAssignment toAssignment() {
    return new SlotAssignment(slot, assignment);
  }
}
