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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** The names of the starmap amenities the objects link to (REQ-P4K-034). */
final class P4kReducedStarmapAmenities {

  /** The amenity types. */
  static final String AMENITIES = "definitions.starmapAmenities";

  private final Map<String, P4kSourced<String>> names = new HashMap<>();

  /**
   * Takes one amenity type.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    String guid = P4kReducedCells.text(row.get("guid"));
    if (guid != null) {
      names.putIfAbsent(guid, P4kReducedCells.sourcedText(row.get("name")));
    }
  }

  /**
   * Resolves the amenities of an object.
   *
   * @param links the cell of the links, or {@code null}
   * @return the names in the order of the links with the strictest origin of links and names; the
   *     absent value when the links are not stated or one of them leads to no name
   */
  @NotNull
  P4kSourced<List<String>> resolve(@Nullable JsonNode links) {
    if (!P4kReducedCells.value(links).isArray()) {
      return P4kSourced.absent();
    }
    List<String> resolved = new ArrayList<>();
    P4kValueOrigin origin = P4kReducedCells.strictest(links);
    for (JsonNode link : P4kReducedCells.list(links)) {
      P4kSourced<String> name = names.getOrDefault(P4kReducedCells.link(link), P4kSourced.absent());
      if (name.value() == null) {
        return P4kSourced.absent();
      }
      resolved.add(name.value());
      origin = origin.and(name.origin());
    }
    return P4kSourced.of(List.copyOf(resolved), origin);
  }
}
