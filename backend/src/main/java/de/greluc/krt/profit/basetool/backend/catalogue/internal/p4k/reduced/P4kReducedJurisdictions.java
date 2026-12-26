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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.HashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** The names of the jurisdictions the starmap objects link to (REQ-P4K-034). */
final class P4kReducedJurisdictions {

  /** The jurisdictions. */
  static final String JURISDICTIONS = "definitions.jurisdictions";

  private final Map<String, P4kSourced<String>> nameIds = new HashMap<>();

  /**
   * Takes one jurisdiction.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    String guid = P4kReducedCells.text(row.get("guid"));
    if (guid != null) {
      nameIds.putIfAbsent(guid, P4kReducedCells.sourcedText(row.get("name")));
    }
  }

  /**
   * Finds the text id of the name of an object's jurisdiction.
   *
   * @param link the cell of the link, or {@code null}
   * @return the id with the stricter origin of the link and the name; without one, {@link
   *     P4kGap#UNSTATED} for an object without a jurisdiction, {@link P4kGap#UNKNOWN} for a link
   *     the catalogue cannot read or names no jurisdiction for, else the gap of the name
   */
  @NotNull
  P4kSourced<String> nameId(@Nullable JsonNode link) {
    P4kSourced<String> target = P4kReducedCells.sourcedLink(link);
    if (target.value() == null) {
      return P4kSourced.missing(target.keepsStored() ? P4kGap.UNKNOWN : P4kGap.UNSTATED);
    }
    return nameIds
        .getOrDefault(target.value(), P4kSourced.missing(P4kGap.UNKNOWN))
        .and(target.origin());
  }
}
