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

import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A loadout as it is stored now, told by its counters alone.
 *
 * @param id its id
 * @param label the counter of name and link
 * @param equipment the counter of slots, paint and assignments
 * @param notes the counter of each private note by the note's id, without its slot or text
 */
public record LoadoutRevision(
    @NotNull UUID id, long label, long equipment, @NotNull @Unmodifiable Map<UUID, Long> notes) {

  /**
   * Copies the notes.
   *
   * @param id its id
   * @param label the counter of name and link
   * @param equipment the counter of slots, paint and assignments
   * @param notes the counter of each private note
   */
  public LoadoutRevision {
    notes = Map.copyOf(notes);
  }

  /**
   * Tells whether nobody wrote the loadout after a known state, its notes aside.
   *
   * @param counters the counters of that state
   * @return whether both counters are the same
   */
  public boolean isAt(@NotNull LoadoutCounters counters) {
    return label == counters.label() && equipment == counters.equipment();
  }
}
