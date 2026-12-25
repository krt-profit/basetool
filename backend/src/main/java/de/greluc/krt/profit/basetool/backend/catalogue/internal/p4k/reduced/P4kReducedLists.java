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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** Reads lists of plain values, each usable as a whole only ({@link P4kReducedEntry#readList}). */
final class P4kReducedLists {

  /** Non-instantiable holder of static helpers. */
  private P4kReducedLists() {}

  /**
   * Reads a list of record links.
   *
   * @param node the node, or {@code null}
   * @return the GUIDs in stored order, a dangling link read as {@code null}
   */
  @NotNull
  static P4kSourced<List<String>> links(@Nullable JsonNode node) {
    return P4kReducedEntry.readList(node, entry -> entry.own(P4kReducedCells::sourcedLink));
  }

  /**
   * Reads a list of texts.
   *
   * @param node the node, or {@code null}
   * @return the texts in stored order
   */
  @NotNull
  static P4kSourced<List<String>> texts(@Nullable JsonNode node) {
    return P4kReducedEntry.readList(node, entry -> entry.required(P4kReducedCells::sourcedText));
  }

  /**
   * Reads a list of GUID texts.
   *
   * @param node the node, or {@code null}
   * @return the GUIDs in stored order
   */
  @NotNull
  static P4kSourced<List<String>> guids(@Nullable JsonNode node) {
    return P4kReducedEntry.readList(node, entry -> entry.required(P4kReducedCells::sourcedGuid));
  }

  /**
   * Reads a list of GUID texts, each with the origin of its own cell.
   *
   * @param node the node, or {@code null}
   * @return the GUIDs in stored order
   */
  @NotNull
  static P4kSourced<List<P4kSourced<String>>> sourcedGuids(@Nullable JsonNode node) {
    return P4kReducedEntry.readList(
        node,
        entry -> {
          String guid = entry.required(P4kReducedCells::sourcedGuid);
          return P4kSourced.of(guid, P4kReducedCells.origin(entry.cell()));
        });
  }
}
