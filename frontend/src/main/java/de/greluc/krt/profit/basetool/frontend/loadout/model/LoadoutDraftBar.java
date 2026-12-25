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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the save bar carries (REQ-LOADOUT-032).
 *
 * @param state the {@link LoadoutDraft} as JSON, which the page sends back with the next edit
 * @param changes the number of slots, top mounts and paints that differ from the saved state
 * @param dropped the names of the parts the last edit left without a slot (REQ-LOADOUT-006)
 */
public record LoadoutDraftBar(
    @NotNull String state, int changes, @NotNull @Unmodifiable List<String> dropped) {

  /**
   * Copies the names.
   *
   * @param state the draft as JSON
   * @param changes the number of changes
   * @param dropped the names of the parts that are gone
   */
  public LoadoutDraftBar {
    dropped = List.copyOf(dropped);
  }
}
