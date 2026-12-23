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

import de.greluc.krt.profit.basetool.backend.catalogue.api.OrbitDistanceFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelTerminalFacts;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** Builds the data of a made-up starmap; every id is derived from a name. */
public final class TravelFactsBuilder {

  /** The system the objects lie in unless said otherwise. */
  public static final UUID STANTON = id("stanton");

  private final List<TravelObjectFacts> objects = new ArrayList<>();
  private final List<TravelTerminalFacts> terminals = new ArrayList<>();
  private final List<OrbitDistanceFacts> orbitDistances = new ArrayList<>();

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
    return placed(
        name,
        null,
        TravelObjectKind.PLANET,
        new StarmapPosition(x, 0, 0),
        obstructionRadius,
        null,
        false);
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
    return placed(
        name, null, TravelObjectKind.STATION, new StarmapPosition(x, y, 0), null, null, true);
  }

  /**
   * Adds an outpost.
   *
   * @param name the outpost's name
   * @param parent the name of the object above it, or {@code null}
   * @param position its position
   * @return this builder
   */
  public TravelFactsBuilder outpost(
      String name, @Nullable String parent, StarmapPosition position) {
    return placed(name, parent, TravelObjectKind.GROUND_PLACE, position, null, null, true);
  }

  /**
   * Adds a moon.
   *
   * @param name the moon's name
   * @param centre its centre
   * @param arrivalRadius the distance in metres at which a jump to it ends, or {@code null}
   * @param obstructionRadius the radius of its sphere in metres, or {@code null}
   * @return this builder
   */
  public TravelFactsBuilder moon(
      String name,
      StarmapPosition centre,
      @Nullable Double arrivalRadius,
      @Nullable Double obstructionRadius) {
    return placed(
        name, null, TravelObjectKind.MOON, centre, obstructionRadius, arrivalRadius, false);
  }

  /**
   * Adds an object the game data places nowhere.
   *
   * @param name the object's name
   * @param orbit the name of its orbit, or {@code null}
   * @return this builder
   */
  public TravelFactsBuilder unplaced(String name, @Nullable String orbit) {
    return object(
        new TravelObjectFacts(
            id(name),
            null,
            TravelObjectKind.OTHER,
            STANTON,
            orbit == null ? null : id(orbit),
            null,
            null,
            null,
            false));
  }

  /**
   * Adds a terminal in Stanton.
   *
   * @param name the terminal's name
   * @param orbit the name of its orbit, or {@code null}
   * @param objects the names of the objects that can give its position, the nearest first
   * @return this builder
   */
  public TravelFactsBuilder terminal(String name, @Nullable String orbit, String... objects) {
    terminals.add(
        new TravelTerminalFacts(
            id(name),
            Arrays.stream(objects).map(TravelFactsBuilder::id).toList(),
            STANTON,
            orbit == null ? null : id(orbit)));
    return this;
  }

  /**
   * Adds a distance between two orbits, in this direction only.
   *
   * @param from the name of the orbit it starts from
   * @param to the name of the orbit it leads to
   * @param gm the distance in gigametres
   * @return this builder
   */
  public TravelFactsBuilder orbitDistance(String from, String to, int gm) {
    orbitDistances.add(new OrbitDistanceFacts(id(from), id(to), gm));
    return this;
  }

  /**
   * Returns the data.
   *
   * @return what was added so far, without a jump tunnel
   */
  public TravelCatalogueFacts build() {
    return new TravelCatalogueFacts(objects, terminals, orbitDistances, new SystemGraph(List.of()));
  }

  private TravelFactsBuilder placed(
      String name,
      @Nullable String parent,
      TravelObjectKind kind,
      StarmapPosition position,
      @Nullable Double obstructionRadius,
      @Nullable Double arrivalRadius,
      boolean waypoint) {
    return object(
        new TravelObjectFacts(
            id(name),
            parent == null ? null : id(parent),
            kind,
            STANTON,
            null,
            position,
            obstructionRadius,
            arrivalRadius,
            waypoint));
  }
}
