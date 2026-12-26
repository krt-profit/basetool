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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A listed blueprint with the item it produces and its place among the stored ones.
 *
 * @param blueprint the record
 * @param produced the GUID of the item record it produces, or {@code null}
 * @param place the record's place among the stored blueprints
 */
record P4kPlacedBlueprint(
    @NotNull P4kBlueprintDto blueprint,
    @Nullable UUID produced,
    @NotNull P4kCoveredBlueprints.Place place) {

  /**
   * Lists the items the stored blueprints of each produced item are linked to (REQ-P4K-054): those
   * the listed blueprints stand for, and those the run keeps whose stored item GUID stays: no
   * listed blueprint stands for them, or its item cannot be read.
   *
   * @param listed the listed blueprints
   * @param kept the stored blueprints the run does not drop
   * @return the items by the GUID of the produced record
   */
  @NotNull
  static Map<UUID, Set<GameItem>> linkedItems(
      @NotNull List<P4kPlacedBlueprint> listed, @NotNull Set<Blueprint> kept) {
    Map<UUID, Set<GameItem>> linked = new HashMap<>();
    Set<Blueprint> placed = Collections.newSetFromMap(new IdentityHashMap<>());
    for (P4kPlacedBlueprint blueprint : listed) {
      if (!blueprint.blueprint().producedItemGuid().keepsStored()) {
        placed.addAll(blueprint.place().rows());
      }
      add(linked, blueprint.produced(), blueprint.place(), kept);
    }
    for (Blueprint row : kept) {
      if (!placed.contains(row)) {
        P4kCoveredBlueprints.Place own = new P4kCoveredBlueprints.Place(List.of(row), false);
        add(linked, row.getProducedItemGuid(), own, kept);
      }
    }
    return linked;
  }

  private static void add(
      @NotNull Map<UUID, Set<GameItem>> linked,
      @Nullable UUID produced,
      @NotNull P4kCoveredBlueprints.Place place,
      @NotNull Set<Blueprint> kept) {
    if (produced != null) {
      linked.computeIfAbsent(produced, _ -> new HashSet<>()).addAll(place.links(kept));
    }
  }
}
