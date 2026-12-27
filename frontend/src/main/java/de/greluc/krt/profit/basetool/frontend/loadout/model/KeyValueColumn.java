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
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** The columns of a mission's loadouts (REQ-MISSION-039). */
public enum KeyValueColumn {
  /** The damage per second, that of the beam weapons beside it. */
  DPS("dps", "beamDps"),
  /** The installed shield capacity. */
  SHIELD("shieldCapacity"),
  /** The damage of every mounted missile. */
  MISSILES("missiles"),
  /** The speed of the quantum drive. */
  QUANTUM_SPEED("quantumSpeed"),
  /** The capacity of the normal cargo hold. */
  CARGO("cargo");

  private static final String LABEL = "loadout.value.";

  private final String heading;
  private final Set<String> labels;

  KeyValueColumn(@NotNull String... values) {
    heading = LABEL + values[0];
    labels = Set.copyOf(List.of(values).stream().map(LABEL::concat).toList());
  }

  /**
   * Names the column.
   *
   * @return the message key of the heading
   */
  public @NotNull String headingKey() {
    return heading;
  }

  /**
   * Picks the column's values.
   *
   * @param line the ship's line
   * @return the values, none when the ship has none
   */
  public @NotNull @Unmodifiable List<ValueLine> of(@NotNull LoadoutLine line) {
    return line.values().stream().filter(value -> labels.contains(value.labelKey())).toList();
  }
}
