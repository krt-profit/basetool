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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A line that leads to the loadout of a ship (REQ-LOADOUT-035).
 *
 * @param shipId the ship
 * @param standard whether no loadout of the ship counts
 * @param stale whether something the owner set no longer holds
 * @param values the values it can name
 */
public record LoadoutLine(
    @NotNull UUID shipId,
    boolean standard,
    boolean stale,
    @NotNull @Unmodifiable List<ValueLine> values) {

  private static final List<LoadoutValueKind> IN_BRIEF =
      List.of(
          LoadoutValueKind.NOMINAL_DPS,
          LoadoutValueKind.BEAM_DPS,
          LoadoutValueKind.SHIELD_CAPACITY);

  /**
   * Copies the values.
   *
   * @param shipId the ship
   * @param standard whether no loadout of the ship counts
   * @param stale whether something no longer holds
   * @param values the values
   */
  public LoadoutLine {
    values = List.copyOf(values);
  }

  /**
   * Lists damage and shield.
   *
   * @return those the ship has
   */
  public @NotNull @Unmodifiable List<ValueLine> inBrief() {
    return values.stream().filter(line -> IN_BRIEF.contains(line.kind())).toList();
  }
}
