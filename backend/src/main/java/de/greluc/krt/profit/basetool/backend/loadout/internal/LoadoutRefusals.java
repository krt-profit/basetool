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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * Collects what one check refuses, so the caller learns every slot a rule concerns and not only the
 * first.
 */
final class LoadoutRefusals {

  /** The refused slots of each broken rule, both in the order they were found. */
  private final Map<LoadoutProblemCode, Set<String>> slotsByCode = new LinkedHashMap<>();

  /**
   * Adds a refused slot.
   *
   * @param code the rule it breaks
   * @param slot the slot's path as the request spells it
   */
  void add(@NotNull LoadoutProblemCode code, @NotNull String slot) {
    slotsByCode.computeIfAbsent(code, _ -> new LinkedHashSet<>()).add(slot);
  }

  /**
   * Refuses the request when anything was refused.
   *
   * @throws LoadoutRefusedException with the rule that was broken first and every slot that breaks
   *     it
   */
  void throwIfAny() {
    if (!slotsByCode.isEmpty()) {
      Map.Entry<LoadoutProblemCode, Set<String>> first = slotsByCode.entrySet().iterator().next();
      throw new LoadoutRefusedException(first.getKey(), List.copyOf(first.getValue()));
    }
  }
}
