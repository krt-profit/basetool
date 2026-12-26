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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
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
  static final String CONFIGURATIONS = "configurations.jumpPointConfigurations";

  /** The placed jump points with their gate entities. */
  static final String ENDPOINTS = "placements.jumpEndpoints";

  /** The datasets this part reads. */
  static final Set<String> PATHS = Set.of(CONFIGURATIONS, ENDPOINTS);

  /** The field naming the GUID of a component's owner. */
  private static final String OWNER_GUID = "ownerGuid";

  private final Map<Component, P4kSourced<String>> sizes = new HashMap<>();
  private final Map<String, List<Gate>> gates = new HashMap<>();

  /**
   * One physical component.
   *
   * @param ownerGuid the GUID of the owning record
   * @param ownerRecordIndex the index of the owning record
   * @param ordinal the component's place among the owner's components
   */
  private record Component(
      @Nullable String ownerGuid, @Nullable Integer ownerRecordIndex, @Nullable Integer ordinal) {

    /**
     * Reads the component an entry names.
     *
     * @param ownerGuid the GUID of its owner
     * @param entry the entry
     * @return the component
     */
    @NotNull
    private static Component of(@Nullable String ownerGuid, @NotNull P4kReducedEntry entry) {
      return new Component(
          ownerGuid, entry.integer("ownerRecordIndex"), entry.integer("componentOrdinal"));
    }
  }

  /**
   * One placed gate of a starmap object.
   *
   * @param configurations the configurations its entities operate
   * @param readable whether the catalogue can read every part of the gate
   * @param origin the strictest origin of the join
   */
  private record Gate(
      @NotNull List<Component> configurations, boolean readable, @NotNull P4kValueOrigin origin) {}

  /**
   * Takes one row.
   *
   * @param path one of {@link #PATHS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    if (CONFIGURATIONS.equals(path)) {
      sizes.putIfAbsent(
          Component.of(P4kReducedCells.text(row.get(OWNER_GUID)), P4kReducedEntry.of(row)),
          P4kReducedCells.sourcedText(row.get("largestShipSizeCode")));
      return;
    }
    String object = P4kReducedCells.text(row.get("starmapRecordGuid"));
    if (object == null) {
      return;
    }
    P4kReducedEntry gate = P4kReducedEntry.of(row).in("gate");
    List<Component> configurations =
        gate.list("entities", P4kReducedJumpPoints::operated).stream()
            .flatMap(List::stream)
            .toList();
    gates
        .computeIfAbsent(object, _ -> new ArrayList<>())
        .add(
            new Gate(
                configurations,
                gate.gap() != P4kGap.UNREADABLE
                    && P4kReducedCells.unreadable(gate.cell(), "gate").isEmpty(),
                gate.strictest().and(P4kReducedCells.origin(row.get("starmapRecordGuid")))));
  }

  /**
   * Reads the configurations a gate entity operates.
   *
   * @param entity the entity
   * @return their components
   */
  @NotNull
  private static List<Component> operated(@NotNull P4kReducedEntry entity) {
    String owner = entity.in("operatingEntity").text(OWNER_GUID);
    return entity.list(
        "operatingConfigurations", configuration -> Component.of(owner, configuration));
  }

  /**
   * Returns the size code of the largest ship a starmap object's gate admits.
   *
   * @param objectGuid the object's GUID, or {@code null}
   * @return the code with the strictest origin of the join; {@link P4kGap#UNKNOWN} for an object
   *     without a gate that operates a configuration, and {@link P4kGap#UNREADABLE} when a part of
   *     a gate cannot be read, one of its configurations is not listed or states no size, or two
   *     disagree
   */
  @NotNull
  P4kSourced<String> largestShipSize(@Nullable String objectGuid) {
    String code = null;
    P4kValueOrigin origin = P4kValueOrigin.UNENCRYPTED;
    for (Gate gate : gates.getOrDefault(objectGuid, List.of())) {
      if (!gate.readable()) {
        return P4kSourced.missing(P4kGap.UNREADABLE);
      }
      for (Component configuration : gate.configurations()) {
        P4kSourced<String> size = sizes.getOrDefault(configuration, P4kSourced.absent());
        if (size.value() == null || (code != null && !code.equals(size.value()))) {
          return P4kSourced.missing(P4kGap.UNREADABLE);
        }
        code = size.value();
        origin = origin.and(gate.origin()).and(size.origin());
      }
    }
    return code == null ? P4kSourced.missing(P4kGap.UNKNOWN) : new P4kSourced<>(code, origin);
  }
}
