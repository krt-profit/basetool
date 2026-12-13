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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * Bounds one depth-first walk over a graph a catalogue row states by reference: a node deeper than
 * {@link #MAX_DEPTH} or already on the path from the root counts as absent, and a walk that enters
 * more than {@link #MAX_VISITS} nodes refuses the catalogue.
 *
 * @param <K> the type of a node's reference
 */
@RequiredArgsConstructor
final class P4kReducedGraphWalk<K> {

  /** The deepest nesting followed below a root. */
  static final int MAX_DEPTH = 32;

  /** The most nodes one walk enters; a child counts once for every parent that lists it. */
  static final int MAX_VISITS = 4096;

  /** What the walk covers, named in the refusal. */
  @NotNull private final String graph;

  /** The nodes on the path from the root to the node entered last. */
  private final Set<K> path = new HashSet<>();

  /** The nodes entered so far. */
  private int visits;

  /**
   * Enters a node unless it is too deep or already on the path.
   *
   * @param node the node's reference
   * @return {@code true} when the walk follows the node; the caller then {@link #leave}s it
   * @throws P4kCatalogueFormatException when the walk enters more than {@link #MAX_VISITS} nodes
   */
  boolean enter(@NotNull K node) {
    if (path.size() > MAX_DEPTH || path.contains(node)) {
      return false;
    }
    visits++;
    if (visits > MAX_VISITS) {
      throw new P4kCatalogueFormatException(
          graph + " expands to more than " + MAX_VISITS + " nodes.",
          new IllegalStateException(graph));
    }
    path.add(node);
    return true;
  }

  /**
   * Leaves a node the walk entered, once its children are walked.
   *
   * @param node the node's reference
   */
  void leave(@NotNull K node) {
    path.remove(node);
  }
}
