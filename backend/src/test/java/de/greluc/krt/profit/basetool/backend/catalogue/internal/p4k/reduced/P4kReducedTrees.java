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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.StreamSupport;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Reads a catalogue held as a tree with the parts of the {@link P4kReducedCatalogueReader}, without
 * writing and parsing it.
 */
public final class P4kReducedTrees {

  /** Non-instantiable holder of static helpers. */
  private P4kReducedTrees() {}

  /**
   * Reads the datasets the import's model is built from.
   *
   * @param root the envelope
   * @param head the head of the catalogue
   * @return the catalogue
   */
  @NotNull
  public static P4kCatalogue catalogue(@NotNull ObjectNode root, @NotNull P4kCatalogueHead head) {
    P4kReducedParts parts = new P4kReducedParts();
    rows(
        root,
        (path, row) -> {
          if (P4kReducedParts.isRead(path)) {
            parts.accept(path, kept(path, row));
          }
        });
    return parts.build(head);
  }

  /**
   * Reads the loadouts.
   *
   * @param root the envelope
   * @return the loadouts in catalogue order
   */
  @NotNull
  public static List<P4kLoadoutDto> loadouts(@NotNull ObjectNode root) {
    JsonNode rows = root.path("catalog").path(P4kCatalogue.LOADOUTS);
    return StreamSupport.stream(rows.spliterator(), false)
        .map(P4kReducedLoadouts::loadout)
        .toList();
  }

  @NotNull
  private static JsonNode kept(@NotNull String path, @NotNull JsonNode row) {
    Set<String> fields = P4kReducedParts.keptFields(path);
    if (fields == null || !(row instanceof ObjectNode object)) {
      return row;
    }
    ObjectNode kept = object.objectNode();
    object.properties().stream()
        .filter(field -> fields.contains(field.getKey()))
        .forEach(field -> kept.set(field.getKey(), field.getValue()));
    return kept;
  }

  private static void rows(@NotNull ObjectNode root, @NotNull BiConsumer<String, JsonNode> action) {
    for (var family : root.path("catalog").properties()) {
      if (family.getValue().isArray()) {
        family.getValue().forEach(row -> action.accept(family.getKey(), row));
      }
      for (var child : family.getValue().properties()) {
        JsonNode dataset = child.getValue();
        String path =
            "rows".equals(child.getKey())
                ? family.getKey()
                : family.getKey() + "." + child.getKey();
        if (dataset.isObject() && P4kReducedParts.isValue(path)) {
          action.accept(path, dataset);
        } else {
          (dataset.isArray() ? dataset : dataset.path("rows"))
              .forEach(row -> action.accept(path, row));
        }
      }
    }
  }
}
