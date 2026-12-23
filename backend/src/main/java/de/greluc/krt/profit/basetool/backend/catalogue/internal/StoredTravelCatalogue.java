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

import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraphSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectKind;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serves the travel model the data the last syncs and imports left. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredTravelCatalogue implements TravelCatalogueReader {

  private static final Sort BY_ID = Sort.by("id");

  private final StarmapObjectRepository objects;
  private final StarSystemRepository starSystems;
  private final StarmapVisibility visibility;
  private final SystemGraphSource systemGraph;

  @NotNull
  @Override
  public TravelCatalogueFacts read() {
    Set<String> liveSystems = visibility.liveSystems();
    Map<String, UUID> systemIds = systemIdsByName();
    List<TravelObjectFacts> facts =
        objects.findAll(BY_ID).stream()
            .map(object ->
                facts(
                    object,
                    systemIdOf(object, systemIds),
                    StarmapVisibility.isVisible(object, liveSystems)))
            .toList();
    return new TravelCatalogueFacts(facts, systemGraph.current());
  }

  @NotNull
  private Map<String, UUID> systemIdsByName() {
    Map<String, UUID> ids = new HashMap<>();
    for (StarSystem system : starSystems.findAll(BY_ID)) {
      String name = StarmapNames.normalise(system.getName());
      if (name != null) {
        ids.putIfAbsent(name, system.getId());
      }
    }
    return ids;
  }

  @Nullable
  private static UUID systemIdOf(
      @NotNull StarmapObject object, @NotNull Map<String, UUID> systemIds) {
    String name = StarmapNames.normalise(object.getStarSystem());
    return name == null ? null : systemIds.get(name);
  }

  @NotNull
  private static TravelObjectFacts facts(
      @NotNull StarmapObject object, @Nullable UUID starSystemId, boolean visible) {
    return new TravelObjectFacts(
        object.getId(),
        object.getParentId(),
        kindOf(object.getType()),
        starSystemId,
        positionOf(object),
        obstructs(object) ? finite(object.getObstructionRadius()) : null,
        finite(object.getArrivalRadius()),
        visible
            && Boolean.TRUE.equals(object.getQuantumDestination())
            && !Boolean.TRUE.equals(object.getBlockTravel()));
  }

  private static boolean obstructs(@NotNull StarmapObject object) {
    return !object.isP4kRetired() && !Boolean.TRUE.equals(object.getIgnoredAsObstacle());
  }

  @NotNull
  private static TravelObjectKind kindOf(@Nullable String type) {
    return switch (StarmapPlaceKind.typeFamily(type)) {
      case "star" -> TravelObjectKind.STAR;
      case "planet" -> TravelObjectKind.PLANET;
      case "moon" -> TravelObjectKind.MOON;
      case "outpost", "landingzone", "pointofinterest" -> TravelObjectKind.GROUND_PLACE;
      case "manmade" -> TravelObjectKind.STATION;
      case null, default -> TravelObjectKind.OTHER;
    };
  }

  @Nullable
  private static StarmapPosition positionOf(@NotNull StarmapObject object) {
    Double x = finite(object.getPositionX());
    Double y = finite(object.getPositionY());
    Double z = finite(object.getPositionZ());
    return x == null || y == null || z == null ? null : new StarmapPosition(x, y, z);
  }

  @Nullable
  private static Double finite(@Nullable Double value) {
    return value != null && Double.isFinite(value) ? value : null;
  }
}
