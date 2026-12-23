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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapSystemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapUexName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraphSource;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Builds the map objects of the star systems from the catalogue (REQ-MAP-009…011). */
@Service
@RequiredArgsConstructor
public class StarmapService {

  private final MapCatalogueReader catalogue;
  private final SystemGraphSource systemGraph;
  private final StarmapProperties properties;
  private final JsonMapper jsonMapper;

  /**
   * Reads the star systems with their map objects and the jump connections between them.
   *
   * @return the starmap; a connection to a system it does not show is left out
   */
  @NotNull
  public StarmapResponse read() {
    MapCatalogueFacts facts = catalogue.read();
    List<StarmapSystemDto> systems =
        facts.systems().stream()
            .map(system -> build(system, facts.objects()))
            .filter(Objects::nonNull)
            .sorted(Comparator.comparing(StarmapSystemDto::name))
            .toList();
    Set<UUID> shown = systems.stream().map(StarmapSystemDto::id).collect(Collectors.toSet());
    return new StarmapResponse(
        systems,
        systemGraph.current().connections().stream()
            .map(StarmapConnectionDto::of)
            .filter(connection ->
                shown.contains(connection.firstSystemId())
                    && shown.contains(connection.secondSystemId()))
            .toList());
  }

  /**
   * Builds a system the starmap shows: a live one, or one that holds a map object.
   *
   * @param system the star system
   * @param all the objects of every system
   * @return the system, or {@code null} when the starmap does not show it
   */
  @Nullable
  private StarmapSystemDto build(
      @NotNull MapSystemFacts system, @NotNull List<MapObjectFacts> all) {
    List<Shown> shown = shownIn(system, all);
    if (shown.isEmpty() && !system.live()) {
      return null;
    }
    BodyGroups groups =
        new BodyGroups(
            shown.stream().filter(one -> one.standing().drawn()).map(Shown::facts).toList(),
            properties.grouping().maxDistanceMetres());
    List<StarmapObjectDto> objects = shown.stream().map(one -> object(one, groups)).toList();
    return new StarmapSystemDto(
        system.id(),
        system.name(),
        checksum(system.name(), objects),
        StarmapKindCountDto.countsOf(objects),
        objects);
  }

  @NotNull
  @Unmodifiable
  private static List<Shown> shownIn(
      @NotNull MapSystemFacts system, @NotNull List<MapObjectFacts> all) {
    List<Shown> shown = new ArrayList<>();
    for (MapObjectFacts facts : all) {
      MapObjectStanding standing =
          system.id().equals(facts.systemId()) ? MapObjectStanding.of(facts) : null;
      if (standing != null) {
        shown.add(new Shown(facts, standing));
      }
    }
    return List.copyOf(shown);
  }

  @NotNull
  private static StarmapObjectDto object(@NotNull Shown shown, @NotNull BodyGroups groups) {
    MapObjectFacts facts = shown.facts();
    MapObjectKind kind = MapObjectKind.of(facts);
    Double radius = facts.bodyRadius();
    return new StarmapObjectDto(
        facts.id(),
        nameOf(facts),
        facts.nameDe(),
        facts.storagePlace(),
        facts.uexNames(),
        kind,
        CelestialBody.of(facts.type()),
        StarmapPositionDto.of(facts.position()),
        radius == null ? null : Math.round(radius),
        groups.bodyOf(facts, kind),
        shown.standing().drawn(),
        shown.standing().mark(),
        kind.showsAtFirst(facts),
        facts.equipment(),
        facts.terminals(),
        facts.shops());
  }

  /**
   * Names an object: by the game, else by its storage place, else by UEX, else by its record.
   *
   * @param facts the object
   * @return the name
   */
  @NotNull
  private static String nameOf(@NotNull MapObjectFacts facts) {
    return Stream.of(
            Stream.ofNullable(facts.name()),
            Stream.ofNullable(facts.storagePlace()),
            facts.uexNames().stream().map(MapUexName::name),
            Stream.ofNullable(facts.className()))
        .flatMap(names -> names)
        .filter(name -> !name.isBlank())
        .findFirst()
        .orElseGet(() -> facts.id().toString());
  }

  @NotNull
  private String checksum(@NotNull String name, @NotNull List<StarmapObjectDto> objects) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return HexFormat.of()
          .formatHex(digest.digest(jsonMapper.writeValueAsBytes(List.of(name, objects))));
    } catch (NoSuchAlgorithmException missing) {
      throw new IllegalStateException("Every Java runtime provides SHA-256", missing);
    }
  }

  /**
   * An object the starmap shows.
   *
   * @param facts the object
   * @param standing whether the map draws it and what it says about it
   */
  private record Shown(@NotNull MapObjectFacts facts, @NotNull MapObjectStanding standing) {}
}
