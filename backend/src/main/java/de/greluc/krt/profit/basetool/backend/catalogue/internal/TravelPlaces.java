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
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelTerminalFacts;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Tells where the UEX places lie for the travel model (REQ-TRADE-010). */
final class TravelPlaces {

  /** The parents a terminal stands in. */
  private static final Set<StarmapPlaceKind> PLACES =
      Set.of(StarmapPlaceKind.CITY, StarmapPlaceKind.SPACE_STATION, StarmapPlaceKind.OUTPOST);

  /** The parents a terminal's place lies at. */
  private static final Set<StarmapPlaceKind> SURROUNDINGS =
      Set.of(StarmapPlaceKind.MOON, StarmapPlaceKind.PLANET, StarmapPlaceKind.ORBIT);

  private final LinkedPlaces places;

  private final StarSystemNames starSystems = new StarSystemNames();

  /** The orbits by star system and name. */
  private final Map<String, UUID> orbitIds;

  /**
   * Prepares the places.
   *
   * @param places the rows of the UEX tables
   */
  TravelPlaces(@NotNull LinkedPlaces places) {
    this.places = places;
    places.of(StarmapPlaceKind.STAR_SYSTEM).stream()
        .sorted(Comparator.comparing(StarmapPlaceRow::id))
        .forEach(row -> starSystems.add(row.name(), row.id()));
    StarmapParentLinks<UUID> orbits = new StarmapParentLinks<>();
    places.of(StarmapPlaceKind.ORBIT).forEach(row -> orbits.put(row, row.id()));
    this.orbitIds = orbits.byKind().getOrDefault(StarmapPlaceKind.ORBIT, Map.of());
  }

  /**
   * Returns the star systems.
   *
   * @return them by name
   */
  @NotNull
  StarSystemNames starSystems() {
    return starSystems;
  }

  /**
   * Finds the orbit of every starmap object a UEX row links to.
   *
   * @return the orbits by object; an object whose rows name different orbits is left out
   */
  @NotNull
  Map<UUID, UUID> orbitsByObject() {
    Map<UUID, UUID> orbits = new HashMap<>();
    statementsByObject(row -> Optional.ofNullable(orbitId(row)))
        .forEach((object, named) -> {
          if (Set.copyOf(named).size() == 1) {
            orbits.put(object, named.getFirst());
          }
        });
    return orbits;
  }

  /**
   * Finds the places every starmap object a row links to lies in.
   *
   * @return the objects of the city, space station and outpost all its rows agree on, nearest first
   */
  @NotNull
  Map<UUID, List<UUID>> enclosingByObject() {
    return parentsByObject(PLACES);
  }

  /**
   * Finds what UEX names around every starmap object a row links to.
   *
   * @return the objects of the moon, planet and orbit all its rows agree on, nearest first
   */
  @NotNull
  Map<UUID, List<UUID>> surroundingsByObject() {
    return parentsByObject(SURROUNDINGS);
  }

  @NotNull
  private Map<UUID, List<UUID>> parentsByObject(@NotNull Set<StarmapPlaceKind> kinds) {
    Map<StarmapPlaceKind, Map<String, UUID>> links = linksOf(kinds);
    Map<UUID, List<UUID>> parents = new HashMap<>();
    statementsByObject(
            row -> Optional.of(row.linkedParents(links)).filter(named -> !named.isEmpty()))
        .forEach((object, named) ->
            parents.put(
                object,
                named.getFirst().stream()
                    .filter(parent -> !parent.equals(object))
                    .filter(parent -> named.stream().allMatch(one -> one.contains(parent)))
                    .toList()));
    return parents;
  }

  /**
   * Reads what the rows linked to each starmap object say. Terminals count only for an object of
   * which no place says anything.
   *
   * @param statement what a row says, empty for nothing
   * @return the statements by object, at least one each
   */
  @NotNull
  private <T> Map<UUID, List<T>> statementsByObject(
      @NotNull Function<StarmapPlaceRow, Optional<T>> statement) {
    Map<UUID, List<T>> ofPlaces = new HashMap<>();
    Map<UUID, List<T>> ofTerminals = new HashMap<>();
    for (StarmapPlaceKind kind : StarmapPlaceKind.values()) {
      Map<UUID, List<T>> statements = kind == StarmapPlaceKind.TERMINAL ? ofTerminals : ofPlaces;
      for (StarmapPlaceRow row : places.of(kind)) {
        UUID object = row.starmapObjectId();
        if (object != null) {
          statement
              .apply(row)
              .ifPresent(
                  said -> statements.computeIfAbsent(object, _ -> new ArrayList<>()).add(said));
        }
      }
    }
    ofTerminals.forEach(ofPlaces::putIfAbsent);
    return ofPlaces;
  }

  /**
   * Describes every terminal.
   *
   * @return the terminals, ordered by id
   */
  @NotNull
  @Unmodifiable
  List<TravelTerminalFacts> terminals() {
    Map<StarmapPlaceKind, Map<String, UUID>> placeLinks = linksOf(PLACES);
    Map<StarmapPlaceKind, Map<String, UUID>> surroundingLinks = linksOf(SURROUNDINGS);
    return places.of(StarmapPlaceKind.TERMINAL).stream()
        .sorted(Comparator.comparing(StarmapPlaceRow::id))
        .map(row ->
            new TravelTerminalFacts(
                row.id(),
                placeObjectsOf(row, placeLinks),
                row.linkedParents(surroundingLinks),
                starSystems.idOf(row.starSystem()),
                orbitId(row)))
        .toList();
  }

  /**
   * Finds what stands at the ends of the jump tunnels (REQ-TRADE-031). The link of a gateway's
   * orbit names its jump point first, unless that lies in another star system; a link to any other
   * object counts as a station there.
   *
   * @param graph the tunnels
   * @param jumpPoints finds the jump points no link names
   * @return one entry per gateway orbit, ordered by orbit
   */
  @NotNull
  @Unmodifiable
  List<GatewayFacts> gateways(@NotNull SystemGraph graph, @NotNull GatewayJumpPoints jumpPoints) {
    Map<JumpGateway, Set<String>> destinations = new HashMap<>();
    for (JumpEdge edge : graph.edges()) {
      destinations
          .computeIfAbsent(edge.from(), _ -> new HashSet<>())
          .add(edge.to().starSystemName());
      destinations
          .computeIfAbsent(edge.to(), _ -> new HashSet<>())
          .add(edge.from().starSystemName());
    }
    Map<UUID, UUID> links = orbitLinks();
    Map<UUID, List<UUID>> stations = stationsByOrbit();
    return destinations.entrySet().stream()
        .sorted(Comparator.comparing(entry -> entry.getKey().orbitId()))
        .map(entry ->
            gatewayAt(
                entry.getKey(),
                entry.getValue(),
                links.get(entry.getKey().orbitId()),
                stations.getOrDefault(entry.getKey().orbitId(), List.of()),
                jumpPoints))
        .toList();
  }

  @NotNull
  private static GatewayFacts gatewayAt(
      @NotNull JumpGateway gateway,
      @NotNull Set<String> destinations,
      @Nullable UUID link,
      @NotNull List<UUID> stations,
      @NotNull GatewayJumpPoints jumpPoints) {
    if (link != null && jumpPoints.isJumpPoint(link)) {
      return new GatewayFacts(
          gateway.orbitId(),
          jumpPoints.liesIn(link, gateway.starSystemId())
              ? link
              : jumpPoints.find(gateway, destinations, stations),
          stations);
    }
    List<UUID> atGateway =
        Stream.concat(Stream.ofNullable(link), stations.stream()).distinct().toList();
    return new GatewayFacts(
        gateway.orbitId(), jumpPoints.find(gateway, destinations, atGateway), atGateway);
  }

  @NotNull
  private Map<UUID, UUID> orbitLinks() {
    Map<UUID, UUID> links = new HashMap<>();
    for (StarmapPlaceRow orbit : places.of(StarmapPlaceKind.ORBIT)) {
      if (orbit.starmapObjectId() != null) {
        links.put(orbit.id(), orbit.starmapObjectId());
      }
    }
    return links;
  }

  @NotNull
  private Map<UUID, List<UUID>> stationsByOrbit() {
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
    return stations;
  }

  @NotNull
  private Map<StarmapPlaceKind, Map<String, UUID>> linksOf(@NotNull Set<StarmapPlaceKind> kinds) {
    return places.links().entrySet().stream()
        .filter(entry -> kinds.contains(entry.getKey()))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  @NotNull
  private static List<UUID> placeObjectsOf(
      @NotNull StarmapPlaceRow terminal, @NotNull Map<StarmapPlaceKind, Map<String, UUID>> links) {
    return Stream.concat(
            Stream.ofNullable(terminal.starmapObjectId()), terminal.linkedParents(links).stream())
        .distinct()
        .toList();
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
}
