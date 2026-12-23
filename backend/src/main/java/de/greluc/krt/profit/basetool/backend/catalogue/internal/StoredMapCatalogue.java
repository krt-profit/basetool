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
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipment;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectPresence;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPresenceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapStationLink;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapSystemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapUexName;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapPlaceRepository.LinkedPlaceRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopKind;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the objects of the starmap from the stored catalogue, a fixed number of queries. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredMapCatalogue implements MapCatalogueReader, MapPresenceReader {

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
    List<StarmapObject> rows = objects.findAll(BY_ID);
    Map<UUID, List<LinkedPlaceRow>> linked = byObject(places.findLinkedPlaces());
    Map<UUID, UUID> placeByTerminal = placeByTerminal();
    Map<UUID, List<MapTerminalFacts>> terminals = terminalsByPlace(placeByTerminal);
    Map<UUID, List<MapShopFacts>> shops = shopsByPlace(placeByTerminal);
    Map<UUID, String> storage =
        places.findStoragePlaces().stream()
            .collect(
                Collectors.toMap(
                    MapPlaceRepository.StorageRow::getId, MapPlaceRepository.StorageRow::getName));
    Set<String> liveSystems = visibility.liveSystems();
    MapObjectSystems systemOf =
        new MapObjectSystems(namesOf(systems), rows, linkedSystemNames(linked));
    return new MapCatalogueFacts(
        systems.stream()
            .map(system ->
                new MapSystemFacts(
                    system.getId(),
                    system.getName(),
                    Boolean.TRUE.equals(system.getIsAvailableLive())))
            .toList(),
        rows.stream()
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
                  row.position(),
                  visibilityOf(row, liveSystems),
                  stationOf(links),
                  links.stream()
                      .map(link ->
                          new MapUexName(link.getName(), link.getCode(), link.getNickname()))
                      .toList(),
                  equipmentOf(links),
                  terminals.getOrDefault(id, List.of()),
                  shops.getOrDefault(id, List.of()));
            })
            .toList());
  }

  @NotNull
  @Unmodifiable
  @Override
  public List<MapObjectPresence> presenceOf(@NotNull Set<UUID> ids) {
    List<StarmapObject> withAncestors = objects.findWithAncestors(ids);
    if (withAncestors.isEmpty()) {
      return List.of();
    }
    Map<UUID, List<LinkedPlaceRow>> linked =
        byObject(
            places.findPlacesLinkedTo(withAncestors.stream().map(StarmapObject::getId).toList()));
    Set<UUID> storage = places.findStoragePlacesAmong(ids);
    Set<String> liveSystems = visibility.liveSystems();
    MapObjectSystems systemOf =
        new MapObjectSystems(
            namesOf(starSystems.findAll(BY_ID)), withAncestors, linkedSystemNames(linked));
    return withAncestors.stream()
        .filter(object -> ids.contains(object.getId()))
        .map(object ->
            new MapObjectPresence(
                object.getId(),
                systemOf.systemOf(object),
                visibilityOf(object, liveSystems),
                object.position() != null,
                linked.containsKey(object.getId()),
                storage.contains(object.getId())))
        .toList();
  }

  @NotNull
  private static Map<UUID, List<LinkedPlaceRow>> byObject(@NotNull List<LinkedPlaceRow> rows) {
    return rows.stream().collect(Collectors.groupingBy(LinkedPlaceRow::getObjectId));
  }

  @NotNull
  private static StarSystemNames namesOf(@NotNull List<StarSystem> systems) {
    StarSystemNames names = new StarSystemNames();
    systems.forEach(system -> names.add(system.getName(), system.getId()));
    return names;
  }

  @NotNull
  private static Map<UUID, List<String>> linkedSystemNames(
      @NotNull Map<UUID, List<LinkedPlaceRow>> linked) {
    Map<UUID, List<String>> names = new HashMap<>();
    linked.forEach((object, places) ->
        names.put(
            object,
            places.stream()
                .flatMap(place -> Stream.ofNullable(place.getStarSystemName()))
                .toList()));
    return names;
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
                    terminal.getId(), terminal.getName(), terminal.getCode(), terminal.getType()));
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

  @NotNull
  private static List<MapEquipment> equipmentOf(@NotNull List<LinkedPlaceRow> links) {
    Set<MapEquipment> equipment = EnumSet.noneOf(MapEquipment.class);
    for (LinkedPlaceRow link : links) {
      if (!link.getLive()) {
        continue;
      }
      addIf(equipment, link.getRefinery(), MapEquipment.REFINERY);
      addIf(equipment, link.getClinic(), MapEquipment.CLINIC);
      addIf(equipment, link.getRefuel(), MapEquipment.REFUEL);
      addIf(equipment, link.getRepair(), MapEquipment.REPAIR);
      addIf(equipment, link.getFreightElevator(), MapEquipment.FREIGHT_ELEVATOR);
      addIf(equipment, link.getLoadingDock(), MapEquipment.LOADING_DOCK);
    }
    return List.copyOf(equipment);
  }

  private static void addIf(
      @NotNull Set<MapEquipment> equipment, boolean present, @NotNull MapEquipment part) {
    if (present) {
      equipment.add(part);
    }
  }
}
