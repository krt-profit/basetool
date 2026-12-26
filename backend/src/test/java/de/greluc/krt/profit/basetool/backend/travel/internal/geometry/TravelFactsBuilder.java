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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GatewayFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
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

  /** The system the objects lie in until {@link #in} names another one. */
  public static final UUID STANTON = id("stanton");

  private final List<TravelObjectFacts> objects = new ArrayList<>();
  private final List<TravelTerminalFacts> terminals = new ArrayList<>();
  private final List<OrbitDistanceFacts> orbitDistances = new ArrayList<>();
  private final List<JumpEdge> edges = new ArrayList<>();
  private final List<GatewayFacts> gateways = new ArrayList<>();
  private UUID system = STANTON;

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
   * Names the connection of a tunnel this builder adds.
   *
   * @param from the name of the one system
   * @param to the name of the other system
   * @return the connection
   */
  public static JumpConnection connection(String from, String to) {
    return JumpConnection.of(edge(from, to));
  }

  /**
   * Names one direction of a tunnel this builder adds.
   *
   * @param from the name of the system it is entered in
   * @param to the name of the system it leads to
   * @return the edge
   */
  public static JumpEdge edge(String from, String to) {
    return new JumpEdge(gatewayOf(from, to), gatewayOf(to, from));
  }

  /**
   * Names the orbit of a gateway this builder adds.
   *
   * @param system the name of the system it lies in
   * @param to the name of the system behind the tunnel
   * @return the orbit's name
   */
  public static String gate(String system, String to) {
    return system + ">" + to;
  }

  private static JumpGateway gatewayOf(String system, String to) {
    return new JumpGateway(id(gate(system, to)), gate(system, to), id(system), system);
  }

  /**
   * Places what is added next in a system.
   *
   * @param name the system's name
   * @return this builder
   */
  public TravelFactsBuilder in(String name) {
    system = id(name);
    return this;
  }

  /**
   * Adds a tunnel in both directions.
   *
   * @param from the name of the one system
   * @param to the name of the other system
   * @return this builder
   */
  public TravelFactsBuilder tunnel(String from, String to) {
    edges.add(edge(from, to));
    edges.add(edge(to, from));
    return this;
  }

  /**
   * Adds the objects at a gateway.
   *
   * @param orbit the name of the gateway's orbit
   * @param jumpPoint the name of the jump point, or {@code null}
   * @param stations the names of its stations
   * @return this builder
   */
  public TravelFactsBuilder gateway(String orbit, @Nullable String jumpPoint, String... stations) {
    gateways.add(
        new GatewayFacts(
            id(orbit),
            jumpPoint == null ? null : id(jumpPoint),
            Arrays.stream(stations).map(TravelFactsBuilder::id).toList()));
    return this;
  }

  /**
   * Adds a jump point players see; it obstructs nothing.
   *
   * @param name its name
   * @param x its x coordinate in metres
   * @param largestShipSize the largest ship its tunnel takes, or {@code null}
   * @return this builder
   */
  public TravelFactsBuilder jumpPoint(
      String name, double x, @Nullable JumpTunnelSize largestShipSize) {
    return jumpPoint(name, x, largestShipSize, true);
  }

  /**
   * Adds a jump point as the game has it, hidden on the starmap.
   *
   * @param name its name
   * @param x its x coordinate in metres
   * @param largestShipSize the largest ship its tunnel takes, or {@code null}
   * @return this builder
   */
  public TravelFactsBuilder hiddenJumpPoint(
      String name, double x, @Nullable JumpTunnelSize largestShipSize) {
    return jumpPoint(name, x, largestShipSize, false);
  }

  private TravelFactsBuilder jumpPoint(
      String name, double x, @Nullable JumpTunnelSize largestShipSize, boolean visible) {
    return object(
        new TravelObjectFacts(
            id(name),
            null,
            TravelObjectKind.OTHER,
            system,
            null,
            List.of(),
            List.of(),
            new StarmapPosition(x, 0, 0),
            null,
            null,
            null,
            visible,
            false,
            largestShipSize));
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
    return planet(name, new StarmapPosition(x, 0, 0), obstructionRadius);
  }

  /**
   * Adds a planet with an obstruction sphere anywhere in space.
   *
   * @param name the planet's name
   * @param centre its centre
   * @param obstructionRadius the radius of its sphere in metres, or {@code null}
   * @return this builder
   */
  public TravelFactsBuilder planet(
      String name, StarmapPosition centre, @Nullable Double obstructionRadius) {
    return placed(name, null, TravelObjectKind.PLANET, centre, obstructionRadius, null, false);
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
    return station(name, new StarmapPosition(x, y, 0));
  }

  /**
   * Adds a station a jump may go over anywhere in space.
   *
   * @param name the station's name
   * @param position its position
   * @return this builder
   */
  public TravelFactsBuilder station(String name, StarmapPosition position) {
    return placed(name, null, TravelObjectKind.STATION, position, null, null, true);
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
   * @param surroundings the names of the objects it lies at, the nearest first
   * @return this builder
   */
  public TravelFactsBuilder unplaced(String name, @Nullable String orbit, String... surroundings) {
    return unplacedIn(name, orbit, List.of(), List.of(surroundings));
  }

  /**
   * Adds an object the game data places nowhere inside other places.
   *
   * @param name the object's name
   * @param orbit the name of its orbit, or {@code null}
   * @param enclosing the names of the places it lies in, the nearest first
   * @param surroundings the names of the objects it lies at, the nearest first
   * @return this builder
   */
  public TravelFactsBuilder unplacedIn(
      String name, @Nullable String orbit, List<String> enclosing, List<String> surroundings) {
    return object(
        new TravelObjectFacts(
            id(name),
            null,
            TravelObjectKind.OTHER,
            system,
            orbit == null ? null : id(orbit),
            enclosing.stream().map(TravelFactsBuilder::id).toList(),
            surroundings.stream().map(TravelFactsBuilder::id).toList(),
            null,
            null,
            null,
            null,
            true,
            false,
            null));
  }

  /**
   * Gives a celestial body added before a surface.
   *
   * @param name the body's name
   * @param radius the radius of its surface in metres
   * @return this builder
   */
  public TravelFactsBuilder surface(String name, double radius) {
    objects.replaceAll(object ->
        object.id().equals(id(name))
            ? new TravelObjectFacts(
                object.id(),
                object.parentId(),
                object.kind(),
                object.starSystemId(),
                object.orbitId(),
                object.enclosingObjectIds(),
                object.surroundingObjectIds(),
                object.position(),
                object.obstructionRadius(),
                object.arrivalRadius(),
                radius,
                object.visible(),
                object.waypoint(),
                object.largestShipSize())
            : object);
    return this;
  }

  /**
   * Hides an object added before from the players.
   *
   * @param name the object's name
   * @return this builder
   */
  public TravelFactsBuilder hide(String name) {
    objects.replaceAll(object ->
        object.id().equals(id(name))
            ? new TravelObjectFacts(
                object.id(),
                object.parentId(),
                object.kind(),
                object.starSystemId(),
                object.orbitId(),
                object.enclosingObjectIds(),
                object.surroundingObjectIds(),
                object.position(),
                object.obstructionRadius(),
                object.arrivalRadius(),
                object.bodyRadius(),
                false,
                false,
                object.largestShipSize())
            : object);
    return this;
  }

  /**
   * Adds a terminal.
   *
   * @param name the terminal's name
   * @param orbit the name of its orbit, or {@code null}
   * @param objects the names of the objects that are its place, the nearest first
   * @return this builder
   */
  public TravelFactsBuilder terminal(String name, @Nullable String orbit, String... objects) {
    return terminal(name, orbit, List.of(objects), List.of());
  }

  /**
   * Adds a terminal whose place lies at something.
   *
   * @param name the terminal's name
   * @param orbit the name of its orbit, or {@code null}
   * @param objects the names of the objects that are its place, the nearest first
   * @param surroundings the names of the objects its place lies at, the nearest first
   * @return this builder
   */
  public TravelFactsBuilder terminal(
      String name, @Nullable String orbit, List<String> objects, List<String> surroundings) {
    terminals.add(
        new TravelTerminalFacts(
            id(name),
            objects.stream().map(TravelFactsBuilder::id).toList(),
            surroundings.stream().map(TravelFactsBuilder::id).toList(),
            system,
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
   * @return what was added so far
   */
  public TravelCatalogueFacts build() {
    return new TravelCatalogueFacts(
        objects, terminals, orbitDistances, new SystemGraph(edges), gateways);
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
            system,
            null,
            List.of(),
            List.of(),
            position,
            obstructionRadius,
            arrivalRadius,
            null,
            true,
            waypoint,
            null));
  }
}
