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
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapStationLink;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapSystemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapUexName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapPlaceRepository.LinkedPlaceRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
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
class StoredMapCatalogue implements MapCatalogueReader {

  private static final Sort BY_ID = Sort.by("id");

  private final StarmapObjectRepository objects;
  private final StarSystemRepository starSystems;
  private final MapPlaceRepository places;
  private final TerminalPlaceObjects terminalPlaces;
  private final StarmapVisibility visibility;

  @NotNull
  @Override
  public MapCatalogueFacts read() {
    List<StarSystem> systems = starSystems.findAll(BY_ID);
    return new MapCatalogueFacts(
        systems.stream()
            .map(system ->
                new MapSystemFacts(
                    system.getId(),
                    system.getName(),
                    Boolean.TRUE.equals(system.getIsAvailableLive())))
            .toList(),
        factsOf(objects.findAll(BY_ID), systems));
  }

  /**
   * Reads one stored starmap object as {@link #read()} does.
   *
   * @param objectId the object
   * @return the object, or empty when there is none
   */
  @NotNull
  Optional<MapObjectFacts> find(@NotNull UUID objectId) {
    List<StarmapObject> line = lineOf(objectId);
    return line.isEmpty()
        ? Optional.empty()
        : factsOf(line, starSystems.findAll(BY_ID)).stream()
            .filter(facts -> facts.id().equals(objectId))
            .findFirst();
  }

  /**
   * Reads an object and its ancestors, which decide the star system of one that names none.
   *
   * @param objectId the object
   * @return the object first, or nothing when it does not exist
   */
  @NotNull
  private List<StarmapObject> lineOf(@NotNull UUID objectId) {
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
    return List.copyOf(line.values());
  }

  @NotNull
  private List<MapObjectFacts> factsOf(
      @NotNull List<StarmapObject> rows, @NotNull List<StarSystem> systems) {
    Map<UUID, List<LinkedPlaceRow>> linked =
        places.findLinkedPlaces().stream()
            .collect(Collectors.groupingBy(LinkedPlaceRow::getObjectId));
    Map<UUID, UUID> placeByTerminal = placeByTerminal();
    Map<UUID, List<MapTerminalFacts>> terminals = terminalsByPlace(placeByTerminal);
    Map<UUID, List<MapShopFacts>> shops = shopsByPlace(placeByTerminal);
    Map<UUID, String> storage =
        places.findStoragePlaces().stream()
            .collect(
                Collectors.toMap(
                    MapPlaceRepository.StorageRow::getId, MapPlaceRepository.StorageRow::getName));
    Set<String> liveSystems = visibility.liveSystems();
    MapObjectSystems systemOf = new MapObjectSystems(systems, rows, linked);
    return rows.stream()
        .map(row -> {
          UUID id = row.getId();
          List<LinkedPlaceRow> links = linked.getOrDefault(id, List.of());
          return new MapObjectFacts(
              id,
              systemOf.systemOf(row),
              row.getType(),
              null,
              row.getClassName(),
              row.getName(),
              row.getNameDe(),
              storage.get(id),
              positionOf(row),
              row.getBodyRadius(),
              row.getSurfaceType(),
              visibilityOf(row, liveSystems),
              stationOf(links),
              links.stream()
                  .map(link -> new MapUexName(link.getName(), link.getCode(), link.getNickname()))
                  .toList(),
              MapPlaceEquipment.of(amenitiesOf(row), links),
              terminals.getOrDefault(id, List.of()),
              shops.getOrDefault(id, List.of()));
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
  private Map<UUID, UUID> placeByTerminal() {
    Map<UUID, UUID> byTerminal = new HashMap<>();
    terminalPlaces.byTerminal().forEach((terminal, place) -> byTerminal.put(terminal.id(), place));
    return byTerminal;
  }

  @NotNull
  private Map<UUID, List<MapTerminalFacts>> terminalsByPlace(
      @NotNull Map<UUID, UUID> placeByTerminal) {
    Map<UUID, List<MapTerminalFacts>> byPlace = new LinkedHashMap<>();
    for (MapPlaceRepository.TerminalRow terminal : places.findShownTerminals()) {
      UUID place = placeByTerminal.get(terminal.getId());
      if (place != null) {
        byPlace
            .computeIfAbsent(place, _ -> new ArrayList<>())
            .add(
                new MapTerminalFacts(
                    terminal.getId(),
                    terminal.getName(),
                    terminal.getCode(),
                    MapTerminalKind.of(terminal.getType())));
      }
    }
    return byPlace;
  }

  @NotNull
  private Map<UUID, List<MapShopFacts>> shopsByPlace(@NotNull Map<UUID, UUID> placeByTerminal) {
    Map<UUID, List<MapShopFacts>> byPlace = new LinkedHashMap<>();
    for (MapPlaceRepository.ShopRow shop : places.findShownShops()) {
      UUID terminalId = shop.getTerminalId();
      UUID place =
          shop.getObjectId() != null || terminalId == null
              ? shop.getObjectId()
              : placeByTerminal.get(terminalId);
      if (place != null) {
        P4kShopKind kind = shop.getKind();
        byPlace
            .computeIfAbsent(place, _ -> new ArrayList<>())
            .add(
                new MapShopFacts(
                    shop.getId(), shop.getName(), kind == null ? null : kind.name(), terminalId));
      }
    }
    return byPlace;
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
