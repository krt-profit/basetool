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
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Asks which parts a slot takes (REQ-LOADOUT-028).
 *
 * @param slot the slot's path
 * @param entries the slots the member sets at present, unsaved ones included
 */
@DtoMirror
public record LoadoutCandidatesRequest(
    @NotNull String slot, @NotNull @Unmodifiable List<SlotEntryRequest> entries) {

  /**
   * Copies the slots.
   *
   * @param slot the slot's path
   * @param entries the slots the member sets at present
   */
  public LoadoutCandidatesRequest {
    entries = List.copyOf(entries);
  }
}
