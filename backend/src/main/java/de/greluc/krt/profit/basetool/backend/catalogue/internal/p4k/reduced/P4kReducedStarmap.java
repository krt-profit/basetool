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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds the starmap objects: {@code definitions.starmapObjects} with the name of their linked
 * {@code definitions.starmapTypes} row, their placement from {@code placements.starmapPlacements}
 * and their storage registration from {@link P4kReducedStorage}. Of several type or placement rows
 * for one GUID, the first counts; a type row without a name leaves the name to a later row.
 */
final class P4kReducedStarmap {

  /** The starmap objects. */
  static final String OBJECTS = "definitions.starmapObjects";

  /** The starmap object types. */
  static final String TYPES = "definitions.starmapTypes";

  /** The placements of bound starmap objects. */
  static final String PLACEMENTS = "placements.starmapPlacements";

  /** The datasets this part reads. */
  static final Set<String> PATHS = Set.of(OBJECTS, TYPES, PLACEMENTS);

  private final List<StarmapObject> objects = new ArrayList<>();
  private final Map<String, String> typeNames = new HashMap<>();
  private final Map<String, Placement> placements = new HashMap<>();

  /**
   * One starmap object row.
   *
   * @param guid the GUID
   * @param className the record name
   * @param recordPath the record path
   * @param nameId the text id of the name
   * @param typeGuid the linked type
   * @param parentGuid the linked parent object
   * @param hideInStarmap whether the starmap hides the object
   */
  private record StarmapObject(
      @Nullable String guid,
      @Nullable String className,
      @Nullable String recordPath,
      @NotNull P4kSourced<String> nameId,
      @Nullable String typeGuid,
      @Nullable String parentGuid,
      @Nullable Boolean hideInStarmap) {}

  /**
   * The placement of one object.
   *
   * @param system the star system
   * @param entityName the placed entity's name
   * @param position the position in metres, or {@code null}
   */
  private record Placement(
      @Nullable String system, @Nullable String entityName, @Nullable List<Double> position) {}

  /**
   * Takes one row.
   *
   * @param path one of {@link #PATHS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    switch (path) {
      case OBJECTS ->
          objects.add(
              new StarmapObject(
                  P4kReducedCells.text(row.get("guid")),
                  P4kReducedCells.text(row.get("className")),
                  P4kReducedCells.text(row.get("recordPath")),
                  P4kReducedCells.sourcedText(row.get("name")),
                  P4kReducedCells.link(row.get("type")),
                  P4kReducedCells.link(row.get("parent")),
                  P4kReducedCells.bool(row.get("hideInStarmap"))));
      case TYPES -> {
        String guid = P4kReducedCells.text(row.get("guid"));
        if (guid != null) {
          typeNames.computeIfAbsent(guid, _ -> P4kReducedCells.text(row.get("name")));
        }
      }
      case PLACEMENTS -> {
        String guid = P4kReducedCells.text(row.get("objectGuid"));
        if (guid != null) {
          placements.computeIfAbsent(
              guid,
              _ ->
                  new Placement(
                      P4kReducedCells.text(row.get("system")),
                      P4kReducedCells.text(row.get("entityName")),
                      position(row.get("position"))));
        }
      }
      default -> throw new IllegalArgumentException("Not a starmap dataset: " + path);
    }
  }

  /**
   * Builds the starmap objects in the order of {@code definitions.starmapObjects}.
   *
   * @param texts the text tables
   * @param storage the storage registrations
   * @return the starmap objects
   */
  @NotNull
  List<P4kStarmapObjectDto> build(
      @NotNull P4kReducedTexts texts, @NotNull P4kReducedStorage storage) {
    Placement none = new Placement(null, null, null);
    List<P4kStarmapObjectDto> out = new ArrayList<>(objects.size());
    for (StarmapObject object : objects) {
      Placement placement =
          object.guid() == null ? none : placements.getOrDefault(object.guid(), none);
      out.add(
          new P4kStarmapObjectDto(
              object.guid(),
              object.className(),
              object.recordPath(),
              texts.resolve(object.nameId()),
              object.typeGuid() == null ? null : typeNames.get(object.typeGuid()),
              object.parentGuid(),
              object.hideInStarmap(),
              placement.system(),
              placement.position(),
              placement.entityName(),
              storage.registration(object.guid()),
              storage.inventoryOf(object.guid())));
    }
    return out;
  }

  /**
   * Reads a position array.
   *
   * @param node the cell, or {@code null}
   * @return the coordinates, or {@code null} when the value is no array
   */
  @Nullable
  private static List<Double> position(@Nullable JsonNode node) {
    if (!P4kReducedCells.value(node).isArray()) {
      return null;
    }
    return P4kReducedCells.list(node).stream().map(P4kReducedCells::number).toList();
  }
}
