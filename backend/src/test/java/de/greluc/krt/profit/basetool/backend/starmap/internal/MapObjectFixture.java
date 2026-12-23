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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipmentFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapStationLink;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapUexName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SurfaceType;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.With;

/** Builds map objects: a visible, unlinked object at the star unless a test says otherwise. */
@With
@AllArgsConstructor(access = AccessLevel.PRIVATE)
class MapObjectFixture {

  /** The star system the objects lie in. */
  static final UUID SYSTEM = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c1");

  /** Metres in a kilometre. */
  private static final double KILOMETRE = 1_000;

  private final UUID id;
  private final UUID systemId;
  private final String type;
  private final String navIcon;
  private final String className;
  private final String name;
  private final String nameDe;
  private final String storagePlace;
  private final StarmapPosition position;
  private final Double bodyRadius;
  private final SurfaceType surfaceType;
  private final MapObjectVisibility visibility;
  private final MapStationLink station;
  private final List<MapUexName> uexNames;
  private final List<MapEquipmentFact> equipment;
  private final List<MapTerminalFacts> terminals;
  private final List<MapShopFacts> shops;

  static MapObjectFixture object(String type, String name) {
    return new MapObjectFixture(
        UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)),
        SYSTEM,
        type,
        null,
        "Record_" + name,
        name,
        null,
        null,
        new StarmapPosition(0, 0, 0),
        null,
        null,
        MapObjectVisibility.VISIBLE,
        MapStationLink.NONE,
        List.of(),
        List.of(),
        List.of(),
        List.of());
  }

  /** Places the object on the x axis, in kilometres from the star. */
  MapObjectFixture at(double kilometres) {
    return withPosition(new StarmapPosition(kilometres * KILOMETRE, 0, 0));
  }

  /** Links the object to a UEX place that is no station. */
  MapObjectFixture linked() {
    return withUexNames(List.of(new MapUexName(name, "CODE", null)));
  }

  MapObjectFacts facts() {
    return new MapObjectFacts(
        id,
        systemId,
        type,
        navIcon,
        className,
        name,
        nameDe,
        storagePlace,
        position,
        bodyRadius,
        surfaceType,
        visibility,
        station,
        uexNames,
        equipment,
        terminals,
        shops);
  }
}
