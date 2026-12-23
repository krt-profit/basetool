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

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.travel.api.Avoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What a journey must not take, and why (REQ-TRADE-029, REQ-TRADE-031). */
final class Closures {

  /** The avoided star systems. */
  private final Set<UUID> systems;

  /** The orbits of the gateways an avoided connection takes out. */
  private final Set<UUID> gatewayOrbits;

  /** The starmap objects at those gateways. */
  private final Set<UUID> gatewayObjects;

  /** The closed tunnels by the two orbits they join. */
  private final Map<Set<UUID>, ClosureReason> tunnels;

  private Closures(
      @NotNull Set<UUID> systems,
      @NotNull Set<UUID> gatewayOrbits,
      @NotNull Set<UUID> gatewayObjects,
      @NotNull Map<Set<UUID>, ClosureReason> tunnels) {
    this.systems = systems;
    this.gatewayOrbits = gatewayOrbits;
    this.gatewayObjects = gatewayObjects;
    this.tunnels = tunnels;
  }

  /**
   * Leaves everything open.
   *
   * @return the closures of a journey without a restriction
   */
  @NotNull
  static Closures none() {
    return new Closures(Set.of(), Set.of(), Set.of(), Map.of());
  }

  /**
   * Finds what the conditions of a journey close.
   *
   * @param conditions the conditions
   * @param graph the tunnels there are
   * @param ends knows the gateways
   * @return the closures
   */
  @NotNull
  static Closures of(
      @NotNull TravelConditions conditions, @NotNull SystemGraph graph, @NotNull LegEnds ends) {
    Avoidances avoided = conditions.avoided();
    if (avoided.equals(Avoidances.NONE) && conditions.largestShip() == null) {
      return none();
    }
    Set<Set<UUID>> avoidedTunnels =
        avoided.connections().stream().map(Closures::keyOf).collect(Collectors.toSet());
    Set<UUID> orbits = new HashSet<>();
    for (JumpConnection connection : graph.connections()) {
      if (avoidedTunnels.contains(keyOf(connection))) {
        orbits.addAll(keyOf(connection));
      }
    }
    Map<Set<UUID>, ClosureReason> tunnels = new HashMap<>();
    for (JumpConnection connection : graph.connections()) {
      ClosureReason reason =
          reasonOf(connection, orbits, avoided.starSystemIds(), conditions.largestShip(), ends);
      if (reason != null) {
        tunnels.put(keyOf(connection), reason);
      }
    }
    return new Closures(
        avoided.starSystemIds(),
        orbits,
        orbits.stream()
            .flatMap(orbit -> ends.objectsAt(orbit).stream())
            .collect(Collectors.toSet()),
        tunnels);
  }

  @Nullable
  private static ClosureReason reasonOf(
      @NotNull JumpConnection connection,
      @NotNull Set<UUID> closedOrbits,
      @NotNull Set<UUID> avoidedSystems,
      @Nullable LandingPadSize largestShip,
      @NotNull LegEnds ends) {
    if (keyOf(connection).stream().anyMatch(closedOrbits::contains)) {
      return ClosureReason.AVOIDED_CONNECTION;
    }
    if (avoidedSystems.contains(connection.first().starSystemId())
        || avoidedSystems.contains(connection.second().starSystemId())) {
      return ClosureReason.AVOIDED_SYSTEM;
    }
    boolean isTooSmall =
        largestShip != null
            && keyOf(connection).stream()
                .flatMap(orbit -> Stream.ofNullable(ends.largestShipAt(orbit)))
                .anyMatch(size -> size.compareTo(largestShip) < 0);
    return isTooSmall ? ClosureReason.SHIP_SIZE : null;
  }

  /**
   * Whether nothing is closed.
   *
   * @return {@code true} when every tunnel and every place is open
   */
  boolean isEmpty() {
    return systems.isEmpty() && tunnels.isEmpty();
  }

  /**
   * Tells why a tunnel is closed.
   *
   * @param connection the tunnel
   * @return the reason, or {@code null} when it is open
   */
  @Nullable
  ClosureReason ofTunnel(@NotNull JumpConnection connection) {
    return tunnels.get(keyOf(connection));
  }

  /**
   * Whether a tunnel may be taken.
   *
   * @param edge the tunnel in one direction
   * @return {@code true} when it is open
   */
  boolean isOpen(@NotNull JumpEdge edge) {
    return ofTunnel(JumpConnection.of(edge)) == null;
  }

  /**
   * Whether a jump may go over a starmap object.
   *
   * @param objectId the object
   * @return {@code false} for an object at the gateway of an avoided connection
   */
  boolean isOpenWaypoint(@NotNull UUID objectId) {
    return !gatewayObjects.contains(objectId);
  }

  /**
   * Tells why a place is no stop.
   *
   * @param starSystemId the place's star system, or {@code null} when unknown
   * @param orbitId the place's orbit, or {@code null} when unknown
   * @param objectId the starmap object that stands for the place, or {@code null}
   * @return the reason, or {@code null} when it may be one
   */
  @Nullable
  ClosureReason ofPlace(
      @Nullable UUID starSystemId, @Nullable UUID orbitId, @Nullable UUID objectId) {
    if (starSystemId != null && systems.contains(starSystemId)) {
      return ClosureReason.AVOIDED_SYSTEM;
    }
    boolean isAtGateway =
        (orbitId != null && gatewayOrbits.contains(orbitId))
            || (objectId != null && gatewayObjects.contains(objectId));
    return isAtGateway ? ClosureReason.AVOIDED_CONNECTION : null;
  }

  /**
   * Lists why tunnels are closed.
   *
   * @return each reason in effect once
   */
  @NotNull
  Set<ClosureReason> reasons() {
    Set<ClosureReason> reasons = EnumSet.noneOf(ClosureReason.class);
    reasons.addAll(tunnels.values());
    return reasons;
  }

  @NotNull
  private static Set<UUID> keyOf(@NotNull JumpConnection connection) {
    return Set.of(connection.first().orbitId(), connection.second().orbitId());
  }
}
