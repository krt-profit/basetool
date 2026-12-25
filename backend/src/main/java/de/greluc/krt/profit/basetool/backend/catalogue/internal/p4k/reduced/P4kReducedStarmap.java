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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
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
   * @param navIcon the navigation icon
   * @param amenities the cell of the amenity links, or {@code null}
   * @param affiliation the record name of the faction
   * @param jurisdiction the cell of the link to the jurisdiction, or {@code null}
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
      @NotNull P4kSourced<String> navIcon,
      @Nullable JsonNode amenities,
      @NotNull P4kSourced<String> affiliation,
      @Nullable JsonNode jurisdiction,
      @NotNull P4kSourced<String> descriptionId) {}

  /**
   * The quantum travel rules of a starmap object type.
   *
   * @param destination whether its objects are quantum-travel destinations
   * @param ignoredAsObstacle whether routing ignores its objects as obstacles
   */
  private record TypeRules(
      @NotNull P4kSourced<Boolean> destination, @NotNull P4kSourced<Boolean> ignoredAsObstacle) {

    /**
     * The rules of an object whose type is missing.
     *
     * @param gap why it is missing
     * @return the missing rules
     */
    @NotNull
    private static TypeRules missing(@NotNull P4kGap gap) {
      return new TypeRules(P4kSourced.missing(gap), P4kSourced.missing(gap));
    }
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

    /**
     * The placement of an object the catalogue does not place.
     *
     * @param complete whether the catalogue lists every placement, so the object has none
     * @return the missing placement
     */
    @NotNull
    private static Placement missing(boolean complete) {
      P4kGap gap = complete ? P4kGap.UNSTATED : P4kGap.UNKNOWN;
      return new Placement(
          P4kSourced.missing(gap), null, P4kSourced.missing(gap), P4kSourced.missing(gap));
    }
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
                  P4kReducedCells.sourcedText(row.get("navIcon")),
                  row.get("amenities"),
                  P4kReducedCells.sourcedLinkName(row.get("affiliation")),
                  row.get("jurisdiction"),
                  P4kReducedCells.sourcedText(row.get("description"))));
      case TYPES -> {
        String guid = P4kReducedCells.text(row.get("guid"));
        P4kSourced<String> name = P4kReducedCells.sourcedText(row.get("name"));
        if (guid != null) {
          typeNames.merge(guid, name, (first, later) -> first.value() == null ? later : first);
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
   * @param jurisdictions the names of the jurisdictions
   * @param complete whether the catalogue lists every object, type and placement
   * @return the starmap objects
   */
  @NotNull
  List<P4kStarmapObjectDto> build(
      @NotNull P4kReducedTexts texts,
      @NotNull P4kReducedStorage storage,
      @NotNull P4kReducedJumpPoints jumpPoints,
      @NotNull P4kReducedStarmapAmenities amenities,
      @NotNull P4kReducedJurisdictions jurisdictions,
      boolean complete) {
    Placement unplaced = Placement.missing(complete);
    List<P4kStarmapObjectDto> out = new ArrayList<>(objects.size());
    for (StarmapObject object : objects) {
      Placement placement =
          object.guid() == null ? unplaced : placements.getOrDefault(object.guid(), unplaced);
      P4kSourced<String> jurisdictionName = jurisdictions.nameId(object.jurisdiction());
      out.add(
          new P4kStarmapObjectDto(
              object.guid(),
              object.className(),
              object.recordPath(),
              object.identityOrigin(),
              texts.resolve(object.nameId()),
              texts.english(object.nameId()).gap(),
              type(object.typeGuid()),
              object.parentGuid(),
              object.hideInStarmap(),
              placement.system(),
              placement.position(),
              placement.entityName(),
              travel(object),
              jumpPoints.largestShipSize(object.guid()),
              new P4kStarmapProfile(
                  object.navIcon(),
                  amenities.resolve(object.amenities()),
                  object.affiliation(),
                  P4kReducedCells.sourcedLinkName(object.jurisdiction()),
                  texts.english(jurisdictionName),
                  texts.german(jurisdictionName),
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
            ? TypeRules.missing(missing(link))
            : typeRules.getOrDefault(link.value(), TypeRules.missing(P4kGap.UNKNOWN));
    return new P4kStarmapTravel(
        P4kReducedCells.sourcedNumberIn(radii, "obstructionRadius"),
        P4kReducedCells.sourcedNumberIn(radii, "arrivalRadius"),
        P4kReducedCells.sourcedNumberIn(radii, "adoptionRadius"),
        rules.destination().and(link.origin()),
        rules.ignoredAsObstacle().and(link.origin()),
        object.blockTravel());
  }

  /**
   * Tells why an object has no type.
   *
   * @param link the link without a value
   * @return its gap
   */
  @NotNull
  private static P4kGap missing(@NotNull P4kSourced<String> link) {
    return link.gap() == null ? P4kGap.UNSTATED : link.gap();
  }

  /**
   * Resolves the name of a linked type.
   *
   * @param link the link to the type
   * @return the type's name with the stricter origin of the link and the name; without one, the gap
   *     of the link or the name, {@link P4kGap#UNKNOWN} for a type the catalogue does not list
   */
  @NotNull
  private P4kSourced<String> type(@NotNull P4kSourced<String> link) {
    return link.value() == null
        ? link
        : typeNames
            .getOrDefault(link.value(), P4kSourced.missing(P4kGap.UNKNOWN))
            .and(link.origin());
  }

  /**
   * Reads a position array.
   *
   * @param node the cell, or {@code null}
   * @return the coordinates with the strictest origin of the array and its elements; without a
   *     complete position, the gap of the array or {@link P4kGap#UNREADABLE}
   */
  @NotNull
  private static P4kSourced<List<Double>> position(@Nullable JsonNode node) {
    if (!P4kReducedCells.value(node).isArray()) {
      return P4kSourced.missing(P4kReducedCells.gap(node));
    }
    List<Double> coordinates = new ArrayList<>();
    for (JsonNode element : P4kReducedCells.list(node)) {
      Double coordinate = P4kReducedCells.number(element);
      if (coordinate == null) {
        return P4kSourced.missing(P4kGap.UNREADABLE);
      }
      coordinates.add(coordinate);
    }
    return new P4kSourced<>(List.copyOf(coordinates), P4kReducedCells.strictest(node));
  }
}
