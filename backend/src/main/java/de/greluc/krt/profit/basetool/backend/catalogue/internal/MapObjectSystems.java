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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapPlaceRepository.LinkedPlaceRow;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the UEX star system of each starmap object: the one whose folder places it, else the one
 * UEX names for a place linked to it, else that of its nearest ancestor with one.
 */
final class MapObjectSystems {

  private final Map<String, UUID> systemIds = new HashMap<>();
  private final Map<UUID, StarmapObject> byId = new HashMap<>();
  private final Map<UUID, List<LinkedPlaceRow>> linked;

  /**
   * Indexes the systems and the objects.
   *
   * @param systems the UEX star systems
   * @param objects the stored starmap objects
   * @param linked the UEX places linked to each object
   */
  MapObjectSystems(
      @NotNull List<StarSystem> systems,
      @NotNull Collection<StarmapObject> objects,
      @NotNull Map<UUID, List<LinkedPlaceRow>> linked) {
    for (StarSystem system : systems) {
      String name = StarmapNames.normalise(system.getName());
      if (name != null) {
        systemIds.putIfAbsent(name, system.getId());
      }
    }
    objects.forEach(object -> byId.put(object.getId(), object));
    this.linked = linked;
  }

  /**
   * Finds the star system of an object.
   *
   * @param object the object
   * @return the UEX star system's id, or {@code null} when none is known
   */
  @Nullable
  UUID systemOf(@NotNull StarmapObject object) {
    Set<UUID> visited = new HashSet<>();
    StarmapObject current = object;
    while (current != null && visited.add(current.getId())) {
      UUID system = ownSystemOf(current);
      if (system != null) {
        return system;
      }
      UUID parent = current.getParentId();
      current = parent == null ? null : byId.get(parent);
    }
    return null;
  }

  @Nullable
  private UUID ownSystemOf(@NotNull StarmapObject object) {
    UUID placed = idOf(object.getStarSystem());
    if (placed != null) {
      return placed;
    }
    return linked.getOrDefault(object.getId(), List.of()).stream()
        .map(link -> idOf(link.getStarSystemName()))
        .filter(Objects::nonNull)
        .findFirst()
        .orElse(null);
  }

  @Nullable
  private UUID idOf(@Nullable String name) {
    String key = StarmapNames.normalise(name);
    return key == null ? null : systemIds.get(key);
  }
}
