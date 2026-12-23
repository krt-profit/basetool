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
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Joins the placed jump points to the jump configurations their gate entities operate, for the
 * largest ship each admits (REQ-P4K-034).
 */
final class P4kReducedJumpPoints {

  /** The jump configurations of the gate entities. */
  private static final String CONFIGURATIONS = "configurations.jumpPointConfigurations";

  /** The placed jump points with their gate entities. */
  private static final String ENDPOINTS = "placements.jumpEndpoints";

  /** The datasets this part reads. */
  static final Set<String> PATHS = Set.of(CONFIGURATIONS, ENDPOINTS);

  private final Map<Component, P4kSourced<String>> sizes = new HashMap<>();
  private final Map<String, List<Gate>> gates = new HashMap<>();

  /**
   * One physical component.
   *
   * @param ownerRecordIndex the index of the owning record
   * @param ordinal the component's place among the owner's components
   */
  private record Component(@Nullable Integer ownerRecordIndex, @Nullable Integer ordinal) {

    /**
     * Reads the component a row names.
     *
     * @param row the row
     * @return the component
     */
    @NotNull
    private static Component of(@NotNull JsonNode row) {
      return new Component(
          P4kReducedCells.integer(row.get("ownerRecordIndex")),
          P4kReducedCells.integer(row.get("componentOrdinal")));
    }
  }

  /**
   * One placed gate of a starmap object.
   *
   * @param configurations the configurations its entities operate
   * @param origin the strictest origin of the join
   */
  private record Gate(@NotNull List<Component> configurations, @NotNull P4kValueOrigin origin) {}

  /**
   * Takes one row.
   *
   * @param path one of {@link #PATHS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    if (CONFIGURATIONS.equals(path)) {
      sizes.putIfAbsent(
          Component.of(row), P4kReducedCells.sourcedText(row.get("largestShipSizeCode")));
      return;
    }
    String object = P4kReducedCells.text(row.get("starmapRecordGuid"));
    if (object == null) {
      return;
    }
    JsonNode gate = row.get("gate");
    List<Component> configurations = new ArrayList<>();
    for (JsonNode entity : P4kReducedCells.list(P4kReducedCells.child(gate, "entities"))) {
      P4kReducedCells.list(P4kReducedCells.child(entity, "operatingConfigurations")).stream()
          .map(Component::of)
          .forEach(configurations::add);
    }
    gates
        .computeIfAbsent(object, _ -> new ArrayList<>())
        .add(
            new Gate(
                configurations,
                P4kReducedCells.strictest(gate)
                    .and(P4kReducedCells.origin(row.get("starmapRecordGuid")))));
  }

  /**
   * Returns the size code of the largest ship a starmap object's gate admits.
   *
   * @param objectGuid the object's GUID, or {@code null}
   * @return the code with the strictest origin of the join; the absent value for an object without
   *     a joined configuration and for one whose configurations disagree
   */
  @NotNull
  P4kSourced<String> largestShipSize(@Nullable String objectGuid) {
    String code = null;
    P4kValueOrigin origin = P4kValueOrigin.UNENCRYPTED;
    for (Gate gate : gates.getOrDefault(objectGuid, List.of())) {
      for (Component configuration : gate.configurations()) {
        P4kSourced<String> size = sizes.getOrDefault(configuration, P4kSourced.absent());
        if (size.value() == null) {
          continue;
        }
        if (code != null && !code.equals(size.value())) {
          return P4kSourced.absent();
        }
        code = size.value();
        origin = origin.and(gate.origin()).and(size.origin());
      }
    }
    return P4kSourced.of(code, origin);
  }
}
