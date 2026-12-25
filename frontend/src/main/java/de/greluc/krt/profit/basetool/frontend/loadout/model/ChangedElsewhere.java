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
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What another page saved while the member edited (REQ-LOADOUT-032).
 *
 * @param slots the first slots whose part differs
 * @param more how many further slots differ
 * @param assignments whether a weapon assignment differs
 * @param paint whether the paint differs
 */
public record ChangedElsewhere(
    @NotNull @Unmodifiable List<Slot> slots, int more, boolean assignments, boolean paint) {

  /**
   * Copies the slots.
   *
   * @param slots the first slots whose part differs
   * @param more how many further slots differ
   * @param assignments whether a weapon assignment differs
   * @param paint whether the paint differs
   */
  public ChangedElsewhere {
    slots = List.copyOf(slots);
  }

  /**
   * One slot.
   *
   * @param name its name after the names of the slots above it
   * @param part the name of the part it holds now, or {@code null} when it holds none
   */
  public record Slot(@NotNull String name, @Nullable String part) {}
}
