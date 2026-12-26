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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapRedirectReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapStationLink;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapSystemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapUexName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapPlaceRepository.LinkedPlaceRow;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the objects of the starmap from the stored catalogue, a fixed number of queries. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredMapCatalogue implements MapCatalogueReader, MapRedirectReader {

  private static final Sort BY_ID = Sort.by("id");

  private final StarmapObjectRepository objects;
  private final StarSystemRepository starSystems;
  private final MapPlaceContentsReader contents;
  private final StarmapVisibility visibility;
  private final StarmapObjectRedirectRepository redirects;

  @NotNull
  @Override
  public MapCatalogueFacts read() {
    List<StarSystem> systems = starSystems.findAll(BY_ID);
    List<StarmapObject> rows = objects.findAll(BY_ID);
    return new MapCatalogueFacts(
        systems.stream()
            .map(system ->
                new MapSystemFacts(
                    system.getId(),
                    system.getName(),
                    Boolean.TRUE.equals(system.getIsAvailableLive())))
            .toList(),
        factsOf(rows, rows, systems, contents.all()));
  }

  @NotNull
  @Override
  public Optional<UUID> redirectOf(@NotNull UUID formerId) {
    return redirects.findTarget(formerId);
  }

  /**
   * Reads one stored starmap object as {@link #read()} does, from the rows that concern it.
   *
   * @param objectId the object
   * @return the object, or empty when there is none
   */
  @NotNull
  Optional<MapObjectFacts> find(@NotNull UUID objectId) {
    Map<UUID, StarmapObject> line = lineOf(objectId);
    if (line.isEmpty()) {
      return Optional.empty();
    }
    return factsOf(
            List.of(line.get(objectId)),
            line.values(),
            starSystems.findAll(BY_ID),
            contents.at(objectId, line.keySet()))
        .stream()
        .findFirst();
  }

  /**
   * Reads an object and its ancestors, which decide the star system of one that names none.
   *
   * @param objectId the object
   * @return the objects by id, empty when the object does not exist
   */
  @NotNull
  private Map<UUID, StarmapObject> lineOf(@NotNull UUID objectId) {
    Map<UUID, StarmapObject> line = new LinkedHashMap<>();
    UUID next = objectId;
    while (next != null && !line.containsKey(next)) {
      StarmapObject object = objects.findById(next).orElse(null);
      if (object == null) {
        break;
      }
      line.put(next, object);
      next = object.getParentId();
    }
    return line;
  }

  /**
   * Puts objects together.
   *
   * @param rows the objects
   * @param known the objects and their ancestors
   * @param systems the UEX star systems
   * @param contents what stands at the objects
   * @return the objects in their order
   */
  @NotNull
  private List<MapObjectFacts> factsOf(
      @NotNull List<StarmapObject> rows,
      @NotNull Collection<StarmapObject> known,
      @NotNull List<StarSystem> systems,
      @NotNull MapPlaceContents contents) {
    Set<String> liveSystems = visibility.liveSystems();
    MapObjectSystems systemOf = new MapObjectSystems(systems, known, contents.linked());
    return rows.stream()
        .map(row -> {
          UUID id = row.getId();
          List<LinkedPlaceRow> links = contents.linked().getOrDefault(id, List.of());
          return new MapObjectFacts(
              id,
              systemOf.systemOf(row),
              row.getType(),
              row.getNavIcon(),
              row.getClassName(),
              row.getName(),
              row.getNameDe(),
              contents.storage().get(id),
              positionOf(row),
              row.getBodyRadius(),
              row.getSurfaceType(),
              visibilityOf(row, liveSystems),
              stationOf(links),
              links.stream()
                  .map(link -> new MapUexName(link.getName(), link.getCode(), link.getNickname()))
                  .toList(),
              MapPlaceEquipment.of(amenitiesOf(row), links),
              contents.terminals().getOrDefault(id, List.of()),
              contents.shops().getOrDefault(id, List.of()));
        })
        .toList();
  }

  /**
   * Lists the amenities of an object.
   *
   * @param object the object
   * @return their names; empty while the import states none
   */
  @NotNull
  static List<String> amenitiesOf(@NotNull StarmapObject object) {
    List<String> amenities = object.getAmenities();
    return amenities == null ? List.of() : amenities;
  }

  @NotNull
  private static MapObjectVisibility visibilityOf(
      @NotNull StarmapObject object, @NotNull Set<String> liveSystems) {
    if (object.isP4kRetired()) {
      return MapObjectVisibility.RETIRED;
    }
    if (object.getVisibilityOverride() == StarmapVisibilityOverride.HIDDEN) {
      return MapObjectVisibility.HIDDEN_BY_ADMIN;
    }
    return StarmapVisibility.isVisible(object, liveSystems)
        ? MapObjectVisibility.VISIBLE
        : MapObjectVisibility.HIDDEN_BY_RULE;
  }

  @NotNull
  private static MapStationLink stationOf(@NotNull List<LinkedPlaceRow> links) {
    if (links.stream().anyMatch(LinkedPlaceRow::getGateway)) {
      return MapStationLink.GATEWAY;
    }
    return links.stream().anyMatch(LinkedPlaceRow::getStation)
        ? MapStationLink.STATION
        : MapStationLink.NONE;
  }

  @Nullable
  private static StarmapPosition positionOf(@NotNull StarmapObject object) {
    Double x = object.getPositionX();
    Double y = object.getPositionY();
    Double z = object.getPositionZ();
    return x == null || y == null || z == null ? null : new StarmapPosition(x, y, z);
  }
}
