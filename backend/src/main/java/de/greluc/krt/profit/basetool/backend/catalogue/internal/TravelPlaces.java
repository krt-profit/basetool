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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GatewayFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelTerminalFacts;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Tells where the UEX places lie for the travel model (REQ-TRADE-010). */
final class TravelPlaces {

  private final LinkedPlaces places;

  /** The star systems by normalised name. */
  private final Map<String, UUID> systemIds;

  /** The orbits by star system and name. */
  private final Map<String, UUID> orbitIds;

  /**
   * Prepares the places.
   *
   * @param places the rows of the UEX tables
   */
  TravelPlaces(@NotNull LinkedPlaces places) {
    this.places = places;
    this.systemIds = systemIds(places);
    StarmapParentLinks<UUID> orbits = new StarmapParentLinks<>();
    places.of(StarmapPlaceKind.ORBIT).forEach(row -> orbits.put(row, row.id()));
    this.orbitIds = orbits.byKind().getOrDefault(StarmapPlaceKind.ORBIT, Map.of());
  }

  /**
   * Finds a star system by name.
   *
   * @param name the UEX name or the game's folder name, or {@code null}
   * @return the UEX star system, or {@code null}
   */
  @Nullable
  UUID starSystemId(@Nullable String name) {
    String normalised = StarmapNames.normalise(name);
    return normalised == null ? null : systemIds.get(normalised);
  }

  /**
   * Finds the orbit of every starmap object a UEX place links to.
   *
   * @return the orbits by object; an object whose places name different orbits is left out
   */
  @NotNull
  Map<UUID, UUID> orbitsByObject() {
    Map<UUID, UUID> orbits = new HashMap<>();
    Set<UUID> clashing = new HashSet<>();
    for (StarmapPlaceKind kind : StarmapPlaceKind.values()) {
      if (kind == StarmapPlaceKind.TERMINAL) {
        continue;
      }
      for (StarmapPlaceRow row : places.of(kind)) {
        UUID object = row.starmapObjectId();
        UUID orbit = orbitId(row);
        if (object == null || orbit == null) {
          continue;
        }
        UUID known = orbits.putIfAbsent(object, orbit);
        if (known != null && !known.equals(orbit)) {
          clashing.add(object);
        }
      }
    }
    orbits.keySet().removeAll(clashing);
    return orbits;
  }

  /**
   * Describes every terminal.
   *
   * @return the terminals, ordered by id
   */
  @NotNull
  @Unmodifiable
  List<TravelTerminalFacts> terminals() {
    Map<StarmapPlaceKind, Map<String, UUID>> belowTheStar = new EnumMap<>(StarmapPlaceKind.class);
    belowTheStar.putAll(places.links());
    belowTheStar.remove(StarmapPlaceKind.STAR_SYSTEM);
    return places.of(StarmapPlaceKind.TERMINAL).stream()
        .sorted(Comparator.comparing(StarmapPlaceRow::id))
        .map(row ->
            new TravelTerminalFacts(
                row.id(),
                objectsOf(row, belowTheStar),
                starSystemId(row.starSystem()),
                orbitId(row)))
        .toList();
  }

  /**
   * Finds what stands at the ends of the jump tunnels.
   *
   * @param graph the tunnels
   * @return one entry per gateway orbit, ordered by orbit
   */
  @NotNull
  @Unmodifiable
  List<GatewayFacts> gateways(@NotNull SystemGraph graph) {
    Map<UUID, UUID> jumpPoints = new HashMap<>();
    for (StarmapPlaceRow orbit : places.of(StarmapPlaceKind.ORBIT)) {
      if (orbit.starmapObjectId() != null) {
        jumpPoints.put(orbit.id(), orbit.starmapObjectId());
      }
    }
    Map<UUID, List<UUID>> stations = new HashMap<>();
    places.of(StarmapPlaceKind.SPACE_STATION).stream()
        .filter(station -> station.starmapObjectId() != null)
        .sorted(Comparator.comparing(StarmapPlaceRow::id))
        .forEach(station -> {
          UUID orbit = orbitId(station);
          if (orbit != null) {
            stations.computeIfAbsent(orbit, _ -> new ArrayList<>()).add(station.starmapObjectId());
          }
        });
    return graph.edges().stream()
        .flatMap(edge -> Stream.of(edge.from().orbitId(), edge.to().orbitId()))
        .distinct()
        .sorted()
        .map(orbit ->
            new GatewayFacts(
                orbit, jumpPoints.get(orbit), stations.getOrDefault(orbit, List.of())))
        .toList();
  }

  @NotNull
  private static List<UUID> objectsOf(
      @NotNull StarmapPlaceRow terminal, @NotNull Map<StarmapPlaceKind, Map<String, UUID>> links) {
    List<UUID> objects = new ArrayList<>();
    if (terminal.starmapObjectId() != null) {
      objects.add(terminal.starmapObjectId());
    }
    terminal.linkedParents(links).stream()
        .filter(object -> !objects.contains(object))
        .forEach(objects::add);
    return objects;
  }

  @Nullable
  private UUID orbitId(@NotNull StarmapPlaceRow row) {
    if (row.kind() == StarmapPlaceKind.ORBIT) {
      return row.id();
    }
    return row.orbit() == null
        ? null
        : orbitIds.get(StarmapNames.key(row.starSystem(), row.orbit()));
  }

  @NotNull
  private static Map<String, UUID> systemIds(@NotNull LinkedPlaces places) {
    Map<String, UUID> ids = new HashMap<>();
    places.of(StarmapPlaceKind.STAR_SYSTEM).stream()
        .sorted(Comparator.comparing(StarmapPlaceRow::id))
        .forEach(row -> {
          String name = StarmapNames.normalise(row.name());
          if (name != null) {
            ids.putIfAbsent(name, row.id());
          }
        });
    return ids;
  }
}
