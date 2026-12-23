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

package de.greluc.krt.profit.basetool.backend.travel.internal.geometry;

import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectKind;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** Builds the data of a made-up starmap; every id is derived from a name. */
public final class TravelFactsBuilder {

  /** The system the objects lie in unless said otherwise. */
  public static final UUID STANTON = id("stanton");

  private final List<TravelObjectFacts> objects = new ArrayList<>();

  /**
   * Derives an id from a name.
   *
   * @param name the name
   * @return the same id for the same name
   */
  public static UUID id(String name) {
    return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
  }

  /**
   * Adds an object as it is.
   *
   * @param object the object
   * @return this builder
   */
  public TravelFactsBuilder object(TravelObjectFacts object) {
    objects.add(object);
    return this;
  }

  /**
   * Adds a planet with an obstruction sphere.
   *
   * @param name the planet's name
   * @param x its x coordinate in metres
   * @param obstructionRadius the radius of its sphere in metres, or {@code null}
   * @return this builder
   */
  public TravelFactsBuilder planet(String name, double x, @Nullable Double obstructionRadius) {
    return object(
        new TravelObjectFacts(
            id(name),
            null,
            TravelObjectKind.PLANET,
            STANTON,
            new StarmapPosition(x, 0, 0),
            obstructionRadius,
            null,
            false));
  }

  /**
   * Adds a station a jump may go over.
   *
   * @param name the station's name
   * @param x its x coordinate in metres
   * @param y its y coordinate in metres
   * @return this builder
   */
  public TravelFactsBuilder station(String name, double x, double y) {
    return object(
        new TravelObjectFacts(
            id(name),
            null,
            TravelObjectKind.STATION,
            STANTON,
            new StarmapPosition(x, y, 0),
            null,
            null,
            true));
  }

  /**
   * Returns the data.
   *
   * @return the objects added so far, without a jump tunnel
   */
  public TravelCatalogueFacts build() {
    return new TravelCatalogueFacts(objects, new SystemGraph(List.of()));
  }
}
