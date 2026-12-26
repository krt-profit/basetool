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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import de.greluc.krt.profit.basetool.frontend.starmap.model.MapShopFacts;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MapTerminalFacts;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MapUexName;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapConnectionDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapKindCountDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapObjectDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapPositionDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapSystemDto;
import java.util.List;
import java.util.UUID;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.Nullable;

/** A small starmap for the tests of the starmap page: two systems joined by a jump connection. */
@UtilityClass
class StarmapFixtures {

  static final UUID STANTON = UUID.fromString("57a70000-0000-4000-8000-000000000001");
  static final UUID PYRO = UUID.fromString("57a70000-0000-4000-8000-000000000002");
  static final UUID HURSTON = UUID.fromString("0b1ec700-0000-4000-8000-000000000001");
  static final UUID ARIAL = UUID.fromString("0b1ec700-0000-4000-8000-000000000002");
  static final UUID NAMELESS = UUID.fromString("0b1ec700-0000-4000-8000-000000000003");
  static final UUID STRAY = UUID.fromString("0b1ec700-0000-4000-8000-000000000004");
  static final UUID LORVILLE = UUID.fromString("0b1ec700-0000-4000-8000-000000000005");

  static final int MAX_MEASURING_POINTS = 7;

  static final StarmapResponse STARMAP = withHurstonNamed("Hurston");

  /**
   * Builds the starmap with another name for Hurston under the same checksum, so the planet's tone
   * differs and the checksum does not tell.
   *
   * @param hurston the planet's name
   * @return the starmap
   */
  static StarmapResponse withHurstonNamed(String hurston) {
    return new StarmapResponse(
        List.of(
            new StarmapSystemDto(PYRO, "Pyro", "c0ffee", List.of(), List.of()),
            new StarmapSystemDto(
                STANTON,
                "Stanton",
                "decade",
                List.of(
                    new StarmapKindCountDto("CELESTIAL_BODY", 4, 4),
                    new StarmapKindCountDto("LANDING_ZONE", 1, 1)),
                List.of(
                    body(HURSTON, hurston, "PLANET", null),
                    body(ARIAL, "Arial", "MOON", HURSTON),
                    body(NAMELESS, "Hurston IX", "PLANET", null),
                    body(STRAY, "Stray", "MOON", null),
                    object(LORVILLE, "Lorville", "LANDING_ZONE", null, HURSTON)))),
        List.of(new StarmapConnectionDto(PYRO, "Stanton Gateway", STANTON, "Pyro Gateway")),
        MAX_MEASURING_POINTS);
  }

  /**
   * Builds the starmap of one system.
   *
   * @param objects its objects
   * @return the starmap
   */
  static StarmapResponse of(StarmapObjectDto... objects) {
    return new StarmapResponse(
        List.of(new StarmapSystemDto(STANTON, "Stanton", "decade", List.of(), List.of(objects))),
        List.of(),
        MAX_MEASURING_POINTS);
  }

  /**
   * Builds a place with all its names.
   *
   * @param id the object
   * @param name the English name
   * @param nameDe the German name, or {@code null}
   * @param storagePlace the name of its storage place, or {@code null}
   * @param uexNames its UEX names
   * @param terminals its terminals
   * @param shops its shops
   * @return the place
   */
  static StarmapObjectDto place(
      UUID id,
      String name,
      @Nullable String nameDe,
      @Nullable String storagePlace,
      List<MapUexName> uexNames,
      List<MapTerminalFacts> terminals,
      List<MapShopFacts> shops) {
    return new StarmapObjectDto(
        id,
        name,
        nameDe,
        storagePlace,
        uexNames,
        "STATION",
        null,
        null,
        null,
        null,
        null,
        false,
        null,
        true,
        List.of(),
        terminals,
        shops,
        0,
        0);
  }

  private static StarmapObjectDto body(UUID id, String name, String body, @Nullable UUID planetId) {
    return object(id, name, "CELESTIAL_BODY", body, planetId);
  }

  private static StarmapObjectDto object(
      UUID id, String name, String kind, @Nullable String body, @Nullable UUID bodyId) {
    return new StarmapObjectDto(
        id,
        name,
        null,
        null,
        List.of(),
        kind,
        body,
        new StarmapPositionDto(1, 2, 3),
        null,
        null,
        bodyId,
        true,
        null,
        true,
        List.of(),
        List.of(),
        List.of(),
        0,
        0);
  }
}
