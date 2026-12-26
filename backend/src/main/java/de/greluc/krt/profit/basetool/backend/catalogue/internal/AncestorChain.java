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

import java.util.LinkedHashSet;
import java.util.SequencedSet;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Walks a tree stored as parent ids from a node to its root. */
final class AncestorChain {

  /** Non-instantiable holder of static helpers. */
  private AncestorChain() {}

  /**
   * Collects a node and every node above it, stopping at a node seen before.
   *
   * @param start the node, or {@code null}
   * @param parentOf answers a node's parent, or {@code null} at the root
   * @return the node, then each parent up to the root; empty without a node
   */
  @NotNull
  static SequencedSet<UUID> of(@Nullable UUID start, @NotNull UnaryOperator<UUID> parentOf) {
    SequencedSet<UUID> chain = new LinkedHashSet<>();
    UUID next = start;
    while (next != null && chain.add(next)) {
      next = parentOf.apply(next);
    }
    return chain;
  }
}
