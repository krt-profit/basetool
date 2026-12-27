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

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapProfile;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapTravel;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The facts of a starmap object the import mirrors column by column (REQ-P4K-034). */
final class P4kStarmapFacts {

  /** The mirrored columns; the names of a jurisdiction are written before its record. */
  static final P4kMirroredFacts<P4kStarmapObjectDto, StarmapObject> FACTS =
      new P4kMirroredFacts<>(
          List.of(
              new P4kMirroredFacts.Fact<>(
                  "type",
                  StarmapObject::getType,
                  StarmapObject::setType,
                  P4kStarmapObjectDto::type),
              new P4kMirroredFacts.Fact<>(
                  "star_system",
                  StarmapObject::getStarSystem,
                  StarmapObject::setStarSystem,
                  P4kStarmapObjectDto::system),
              new P4kMirroredFacts.Fact<>(
                  "hide_in_starmap",
                  StarmapObject::getHideInStarmap,
                  StarmapObject::setHideInStarmap,
                  P4kStarmapObjectDto::hideInStarmap),
              new P4kMirroredFacts.Fact<>(
                  "position_x",
                  StarmapObject::getPositionX,
                  StarmapObject::setPositionX,
                  record -> record.coordinate(0)),
              new P4kMirroredFacts.Fact<>(
                  "position_y",
                  StarmapObject::getPositionY,
                  StarmapObject::setPositionY,
                  record -> record.coordinate(1)),
              new P4kMirroredFacts.Fact<>(
                  "position_z",
                  StarmapObject::getPositionZ,
                  StarmapObject::setPositionZ,
                  record -> record.coordinate(2)),
              travel(
                  "obstruction_radius",
                  StarmapObject::getObstructionRadius,
                  StarmapObject::setObstructionRadius,
                  P4kStarmapTravel::obstructionRadius),
              travel(
                  "arrival_radius",
                  StarmapObject::getArrivalRadius,
                  StarmapObject::setArrivalRadius,
                  P4kStarmapTravel::arrivalRadius),
              travel(
                  "adoption_radius",
                  StarmapObject::getAdoptionRadius,
                  StarmapObject::setAdoptionRadius,
                  P4kStarmapTravel::adoptionRadius),
              travel(
                  "quantum_destination",
                  StarmapObject::getQuantumDestination,
                  StarmapObject::setQuantumDestination,
                  P4kStarmapTravel::destination),
              travel(
                  "ignored_as_obstacle",
                  StarmapObject::getIgnoredAsObstacle,
                  StarmapObject::setIgnoredAsObstacle,
                  P4kStarmapTravel::ignoredAsObstacle),
              travel(
                  "block_travel",
                  StarmapObject::getBlockTravel,
                  StarmapObject::setBlockTravel,
                  P4kStarmapTravel::blocked),
              new P4kMirroredFacts.Fact<>(
                  "largest_ship_size",
                  StarmapObject::getLargestShipSize,
                  StarmapObject::setLargestShipSize,
                  P4kStarmapFacts::largestShipSize),
              new P4kMirroredFacts.Fact<>(
                  "nav_icon",
                  StarmapObject::getNavIcon,
                  StarmapObject::setNavIcon,
                  record -> record.profile().navIcon()),
              new P4kMirroredFacts.Fact<P4kStarmapObjectDto, StarmapObject, List<String>>(
                  "amenities",
                  StarmapObject::getAmenities,
                  StarmapObject::setAmenities,
                  record -> record.profile().amenities(),
                  names -> String.join(", ", names)),
              new P4kMirroredFacts.Fact<>(
                  "affiliation",
                  StarmapObject::getAffiliation,
                  StarmapObject::setAffiliation,
                  record -> record.profile().affiliation()),
              jurisdictionName(
                  "jurisdiction_name",
                  StarmapObject::getJurisdictionName,
                  StarmapObject::setJurisdictionName,
                  P4kStarmapProfile::jurisdictionName),
              jurisdictionName(
                  "jurisdiction_name_de",
                  StarmapObject::getJurisdictionNameDe,
                  StarmapObject::setJurisdictionNameDe,
                  P4kStarmapProfile::jurisdictionNameDe),
              new P4kMirroredFacts.Fact<>(
                  "jurisdiction",
                  StarmapObject::getJurisdiction,
                  StarmapObject::setJurisdiction,
                  record -> record.profile().jurisdiction()),
              new P4kMirroredFacts.Fact<>(
                  "body_radius",
                  StarmapObject::getBodyRadius,
                  StarmapObject::setBodyRadius,
                  record -> record.profile().bodyRadius())));

  /** Non-instantiable holder of the columns. */
  private P4kStarmapFacts() {}

  /**
   * Reads the English description.
   *
   * @param record the record
   * @return the text, or {@code null} when the catalogue states none
   */
  @Nullable
  static String descriptionEn(@NotNull P4kStarmapObjectDto record) {
    return StringNormalization.blankToNull(P4kLocalisedText.enOf(record.profile().description()));
  }

  /**
   * Reads the German description.
   *
   * @param record the record
   * @return the text, or {@code null} when the catalogue states none
   */
  @Nullable
  static String descriptionDe(@NotNull P4kStarmapObjectDto record) {
    return StringNormalization.blankToNull(P4kLocalisedText.deOf(record.profile().description()));
  }

  /**
   * Reads the largest ship a jump gate admits.
   *
   * @param record the record
   * @return the size, {@link P4kGap#UNKNOWN} for a code the Basetool does not know
   */
  @NotNull
  static P4kSourced<JumpTunnelSize> largestShipSize(@NotNull P4kStarmapObjectDto record) {
    return unknownShipSize(record) == null
        ? record.largestShipSizeCode().map(JumpTunnelSize::parse)
        : P4kSourced.missing(P4kGap.UNKNOWN);
  }

  /**
   * Finds a size code of a jump gate the Basetool does not know.
   *
   * @param record the record
   * @return the code, or {@code null} for a known or a missing one
   */
  @Nullable
  static String unknownShipSize(@NotNull P4kStarmapObjectDto record) {
    String code = record.largestShipSizeCode().value();
    return code == null || JumpTunnelSize.parse(code) != null ? null : code;
  }

  @NotNull
  private static <V> P4kMirroredFacts.Fact<P4kStarmapObjectDto, StarmapObject, V> travel(
      @NotNull String column,
      @NotNull Function<StarmapObject, V> stored,
      @NotNull BiConsumer<StarmapObject, V> setter,
      @NotNull Function<P4kStarmapTravel, P4kSourced<V>> stated) {
    return new P4kMirroredFacts.Fact<>(
        column, stored, setter, record -> stated.apply(record.travel()));
  }

  /**
   * Builds the column of a jurisdiction's name. A name the catalogue does not give keeps the stored
   * one only while the object keeps its jurisdiction.
   *
   * @param column the column
   * @param stored reads the stored name
   * @param setter writes the name
   * @param stated reads the name the record states
   * @return the column
   */
  @NotNull
  private static P4kMirroredFacts.Fact<P4kStarmapObjectDto, StarmapObject, String> jurisdictionName(
      @NotNull String column,
      @NotNull Function<StarmapObject, String> stored,
      @NotNull BiConsumer<StarmapObject, String> setter,
      @NotNull Function<P4kStarmapProfile, P4kSourced<String>> stated) {
    return new P4kMirroredFacts.Fact<P4kStarmapObjectDto, StarmapObject, String>(
            column, stored, setter, record -> stated.apply(record.profile()))
        .outdatedWhen(P4kStarmapFacts::changesJurisdiction);
  }

  /**
   * Whether a record states another jurisdiction than the object has.
   *
   * @param record the record
   * @param row the object before its jurisdiction is written
   * @return {@code false} as well when the record gives none
   */
  private static boolean changesJurisdiction(
      @NotNull P4kStarmapObjectDto record, @NotNull StarmapObject row) {
    String jurisdiction = record.profile().jurisdiction().value();
    return jurisdiction != null && !jurisdiction.equals(row.getJurisdiction());
  }
}
