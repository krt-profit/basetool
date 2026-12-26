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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kFaultPlan.Case;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * The faults of which one import did not tell whether the report names them, because what it
 * reports may stand for another fault of the same import; another one tries them apart from it.
 */
final class P4kFaultDoubts {

  /** The faults each fault was or may be taken for. */
  private final Map<Case, Set<Case>> taken = new IdentityHashMap<>();

  /** The faults to try again, in the order they were noted. */
  private final List<Case> open = new ArrayList<>();

  /**
   * Notes that what the report names may be a fault or others.
   *
   * @param one the fault
   * @param others the faults of the same import, the fault itself not counted
   */
  void add(@NotNull Case one, @NotNull Collection<Case> others) {
    List<Case> further = others.stream().filter(other -> other != one).toList();
    for (Case other : further) {
      partners(one).add(other);
      partners(other).add(one);
    }
    if (!further.isEmpty() && open.stream().noneMatch(noted -> noted == one)) {
      open.add(one);
    }
  }

  @NotNull
  private Set<Case> partners(@NotNull Case one) {
    return taken.computeIfAbsent(one, _ -> Collections.newSetFromMap(new IdentityHashMap<>()));
  }

  /**
   * Whether an import must not try two faults together.
   *
   * @param one a fault
   * @param other another fault
   * @return {@code true} when one was or may be taken for the other
   */
  boolean isBetween(@NotNull Case one, @NotNull Case other) {
    return taken.getOrDefault(one, Set.of()).contains(other);
  }

  /**
   * Returns the faults to try again and forgets them.
   *
   * @return the faults noted since the last call
   */
  @NotNull
  List<Case> takeOpen() {
    List<Case> again = List.copyOf(open);
    open.clear();
    return again;
  }
}
