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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The names an APPLY took off its rows and has not written to the database yet. A name is unique
 * per kind there, and a flush writes the new rows first and the changed ones in the order of their
 * ids, so a row that takes a name another one gave up needs that change written before it.
 */
final class P4kReleasedNames {

  /** The released names per kind. */
  private final Map<P4kKind, Set<String>> released = new EnumMap<>(P4kKind.class);

  /**
   * Records that a row of an APPLY gave a name up.
   *
   * @param kind the kind
   * @param name the name the row held, or {@code null}
   */
  void release(@NotNull P4kKind kind, @Nullable String name) {
    if (name != null) {
      released.computeIfAbsent(kind, _ -> new HashSet<>()).add(name);
    }
  }

  /**
   * Writes the pending changes when a row is about to take a name another one gave up.
   *
   * @param kind the kind
   * @param name the name the row takes
   * @param flush writes the pending changes to the database
   */
  void take(@NotNull P4kKind kind, @NotNull String name, @NotNull Runnable flush) {
    if (released.getOrDefault(kind, Set.of()).contains(name)) {
      flush.run();
      released.remove(kind);
    }
  }
}
