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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapProfile;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapTravel;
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
 * and their storage registration from {@link P4kReducedStorage}, and the largest ship of a jump
 * gate from {@link P4kReducedJumpPoints}. Of several type or placement rows for one GUID, the first
 * counts; a type row without a name leaves the name to a later row. Each value keeps its origin
 * (REQ-P4K-085); the type takes the stricter of the link and the type's name.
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
  private final Map<String, P4kSourced<String>> typeNames = new HashMap<>();
  private final Map<String, TypeRules> typeRules = new HashMap<>();
  private final Map<String, Placement> placements = new HashMap<>();

  /**
   * One starmap object row.
   *
   * @param guid the GUID
   * @param className the record name
   * @param recordPath the record path
   * @param identityOrigin the strictest origin of the GUID, the record name and the record path
   * @param nameId the text id of the name
   * @param typeGuid the linked type
   * @param parentGuid the linked parent object
   * @param hideInStarmap whether the starmap hides the object
   * @param travelData the cell of the quantum travel radii, or {@code null}
   * @param blockTravel whether the object is closed to quantum travel
   * @param amenities the cell of the amenity links, or {@code null}
   * @param affiliation the record name of the faction
   * @param jurisdiction the record name of the jurisdiction
   * @param descriptionId the text id of the description
   */
  private record StarmapObject(
      @Nullable String guid,
      @Nullable String className,
      @Nullable String recordPath,
      @NotNull P4kValueOrigin identityOrigin,
      @NotNull P4kSourced<String> nameId,
      @NotNull P4kSourced<String> typeGuid,
      @NotNull P4kSourced<String> parentGuid,
      @NotNull P4kSourced<Boolean> hideInStarmap,
      @Nullable JsonNode travelData,
      @NotNull P4kSourced<Boolean> blockTravel,
      @Nullable JsonNode amenities,
      @NotNull P4kSourced<String> affiliation,
      @NotNull P4kSourced<String> jurisdiction,
      @NotNull P4kSourced<String> descriptionId) {}

  /**
   * The quantum travel rules of a starmap object type.
   *
   * @param destination whether its objects are quantum-travel destinations
   * @param ignoredAsObstacle whether routing ignores its objects as obstacles
   */
  private record TypeRules(
      @NotNull P4kSourced<Boolean> destination, @NotNull P4kSourced<Boolean> ignoredAsObstacle) {

    /** The rules of a type the catalogue does not list. */
    private static final TypeRules NONE = new TypeRules(P4kSourced.absent(), P4kSourced.absent());
  }

  /**
   * The placement of one object.
   *
   * @param system the star system
   * @param entityName the placed entity's name
   * @param position the position in metres
   * @param bodyRadius the radius of a celestial body's surface in metres
   */
  private record Placement(
      @NotNull P4kSourced<String> system,
      @Nullable String entityName,
      @NotNull P4kSourced<List<Double>> position,
      @NotNull P4kSourced<Double> bodyRadius) {

    /** The placement of an object the catalogue does not place. */
    private static final Placement NONE =
        new Placement(P4kSourced.absent(), null, P4kSourced.absent(), P4kSourced.absent());
  }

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
                  P4kReducedCells.identityOrigin(row),
                  P4kReducedCells.sourcedText(row.get("name")),
                  P4kReducedCells.sourcedLink(row.get("type")),
                  P4kReducedCells.sourcedLink(row.get("parent")),
                  P4kReducedCells.sourcedBool(row.get("hideInStarmap")),
                  row.get("quantumTravelData"),
                  P4kReducedCells.sourcedBool(row.get("blockTravel")),
                  row.get("amenities"),
                  P4kReducedCells.sourcedLinkName(row.get("affiliation")),
                  P4kReducedCells.sourcedLinkName(row.get("jurisdiction")),
                  P4kReducedCells.sourcedText(row.get("description"))));
      case TYPES -> {
        String guid = P4kReducedCells.text(row.get("guid"));
        P4kSourced<String> name = P4kReducedCells.sourcedText(row.get("name"));
        if (guid != null && name.value() != null) {
          typeNames.putIfAbsent(guid, name);
        }
        if (guid != null) {
          typeRules.putIfAbsent(
              guid,
              new TypeRules(
                  P4kReducedCells.sourcedBool(row.get("validQuantumTravelDestination")),
                  P4kReducedCells.sourcedBool(row.get("ignoreAsRoutingObstacle"))));
        }
      }
      case PLACEMENTS -> {
        String guid = P4kReducedCells.text(row.get("objectGuid"));
        if (guid != null) {
          placements.computeIfAbsent(
              guid,
              _ ->
                  new Placement(
                      P4kReducedCells.sourcedText(row.get("system")),
                      P4kReducedCells.text(row.get("entityName")),
                      position(row.get("position")),
                      P4kReducedCells.sourcedNumber(row.get("planetRadius"))));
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
   * @param jumpPoints the jump gates
   * @param amenities the names of the amenities
   * @return the starmap objects
   */
  @NotNull
  List<P4kStarmapObjectDto> build(
      @NotNull P4kReducedTexts texts,
      @NotNull P4kReducedStorage storage,
      @NotNull P4kReducedJumpPoints jumpPoints,
      @NotNull P4kReducedStarmapAmenities amenities) {
    List<P4kStarmapObjectDto> out = new ArrayList<>(objects.size());
    for (StarmapObject object : objects) {
      Placement placement =
          object.guid() == null
              ? Placement.NONE
              : placements.getOrDefault(object.guid(), Placement.NONE);
      out.add(
          new P4kStarmapObjectDto(
              object.guid(),
              object.className(),
              object.recordPath(),
              object.identityOrigin(),
              texts.resolve(object.nameId()),
              type(object.typeGuid()),
              object.parentGuid(),
              object.hideInStarmap(),
              placement.system(),
              placement.position(),
              placement.entityName(),
              travel(object),
              jumpPoints.largestShipSize(object.guid()),
              new P4kStarmapProfile(
                  amenities.resolve(object.amenities()),
                  object.affiliation(),
                  object.jurisdiction(),
                  placement.bodyRadius(),
                  texts.resolve(object.descriptionId())),
              storage.registration(object.guid()),
              storage.inventoryOf(object.guid())));
    }
    return out;
  }

  /**
   * Assembles the quantum travel facts of an object.
   *
   * @param object the object
   * @return its radii, the rules of its type and its own block
   */
  @NotNull
  private P4kStarmapTravel travel(@NotNull StarmapObject object) {
    JsonNode radii = object.travelData();
    P4kSourced<String> link = object.typeGuid();
    TypeRules rules =
        link.value() == null
            ? TypeRules.NONE
            : typeRules.getOrDefault(link.value(), TypeRules.NONE);
    return new P4kStarmapTravel(
        P4kReducedCells.sourcedNumberIn(radii, "obstructionRadius"),
        P4kReducedCells.sourcedNumberIn(radii, "arrivalRadius"),
        P4kReducedCells.sourcedNumberIn(radii, "adoptionRadius"),
        linked(rules.destination(), link),
        linked(rules.ignoredAsObstacle(), link),
        object.blockTravel());
  }

  /**
   * Gives a value of a linked record the stricter origin of the value and the link.
   *
   * @param value the value
   * @param link the link
   * @param <V> the value type
   * @return the value, the absent value when it is not stated
   */
  @NotNull
  private static <V> P4kSourced<V> linked(
      @NotNull P4kSourced<V> value, @NotNull P4kSourced<String> link) {
    return P4kSourced.of(value.value(), value.origin().and(link.origin()));
  }

  /**
   * Resolves the name of a linked type.
   *
   * @param link the link to the type
   * @return the type's name with the stricter origin of the link and the name, the absent value
   *     when the link or the name is absent
   */
  @NotNull
  private P4kSourced<String> type(@NotNull P4kSourced<String> link) {
    P4kSourced<String> name = link.value() == null ? null : typeNames.get(link.value());
    return name == null ? P4kSourced.absent() : linked(name, link);
  }

  /**
   * Reads a position array.
   *
   * @param node the cell, or {@code null}
   * @return the coordinates with the strictest origin of the array and its elements; the absent
   *     value when the value is no array
   */
  @NotNull
  private static P4kSourced<List<Double>> position(@Nullable JsonNode node) {
    if (!P4kReducedCells.value(node).isArray()) {
      return P4kSourced.absent();
    }
    return new P4kSourced<>(
        P4kReducedCells.list(node).stream().map(P4kReducedCells::number).toList(),
        P4kReducedCells.strictest(node));
  }
}
