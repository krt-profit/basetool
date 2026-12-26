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

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the jump point of a gateway no link names one for (REQ-TRADE-031): the one whose game name
 * names both ends of the tunnel, else the one beside the gateway station. Two that fit equally well
 * are none.
 */
final class GatewayJumpPoints {

  /** How far a jump point may lie from its gateway station, in metres. */
  static final double NEAR_METRES = 200_000;

  private static final String JUMP_POINT = "jumppoint";

  private final Map<UUID, StarmapObject> objects = new HashMap<>();
  private final MapObjectSystems systems;

  /** The placed jump points the game still has, by star system. */
  private final Map<UUID, List<JumpPoint>> placed = new HashMap<>();

  /**
   * Indexes the objects.
   *
   * @param objects the stored starmap objects
   * @param systems finds their star systems
   */
  GatewayJumpPoints(@NotNull Collection<StarmapObject> objects, @NotNull MapObjectSystems systems) {
    this.systems = systems;
    for (StarmapObject object : objects) {
      this.objects.put(object.getId(), object);
      UUID system = isStillJumpPoint(object) ? systems.systemOf(object) : null;
      StarmapPosition position = object.position();
      if (system != null && position != null) {
        placed
            .computeIfAbsent(system, _ -> new ArrayList<>())
            .add(new JumpPoint(object.getId(), StarmapNames.normalise(object.getName()), position));
      }
    }
  }

  /**
   * Whether an object is a jump point the game still has.
   *
   * @param objectId the object
   * @return {@code true} for a jump point
   */
  boolean isJumpPoint(@NotNull UUID objectId) {
    StarmapObject object = objects.get(objectId);
    return object != null && isStillJumpPoint(object);
  }

  /**
   * Whether an object lies in a star system.
   *
   * @param objectId the object
   * @param starSystemId the star system
   * @return {@code false} for an unknown object and one in no known system too
   */
  boolean liesIn(@NotNull UUID objectId, @NotNull UUID starSystemId) {
    StarmapObject object = objects.get(objectId);
    return object != null && starSystemId.equals(systems.systemOf(object));
  }

  /**
   * Finds the jump point of a gateway.
   *
   * @param gateway the gateway
   * @param destinations the names of the star systems its tunnels lead to
   * @param stationIds the objects of the stations in its orbit
   * @return the jump point, or {@code null} when none or more than one fits
   */
  @Nullable
  UUID find(
      @NotNull JumpGateway gateway,
      @NotNull Collection<String> destinations,
      @NotNull Collection<UUID> stationIds) {
    List<JumpPoint> inSystem = placed.getOrDefault(gateway.starSystemId(), List.of());
    Set<String> names =
        destinations.stream()
            .map(destination -> nameOf(gateway.starSystemName(), destination))
            .collect(Collectors.toSet());
    List<JumpPoint> found =
        inSystem.stream().filter(point -> names.contains(point.name())).toList();
    if (found.isEmpty()) {
      List<StarmapPosition> stations = positionsOf(stationIds, gateway.starSystemId());
      found = inSystem.stream().filter(point -> point.isNear(stations)).toList();
    }
    return found.size() == 1 ? found.getFirst().id() : null;
  }

  /** The game names a jump point by its own star system, then by the one it leads to. */
  @Nullable
  private static String nameOf(@NotNull String here, @NotNull String there) {
    return StarmapNames.normalise(here + " " + there + " Jump Point");
  }

  @NotNull
  private List<StarmapPosition> positionsOf(
      @NotNull Collection<UUID> objectIds, @NotNull UUID starSystemId) {
    return objectIds.stream()
        .filter(objectId -> liesIn(objectId, starSystemId))
        .map(objects::get)
        .map(StarmapObject::position)
        .filter(Objects::nonNull)
        .toList();
  }

  private static boolean isStillJumpPoint(@NotNull StarmapObject object) {
    return !object.isP4kRetired()
        && JUMP_POINT.equals(StarmapPlaceKind.typeFamily(object.getType()));
  }

  /**
   * A placed jump point.
   *
   * @param id the starmap object
   * @param name its normalised English game name, or {@code null}
   * @param position its position
   */
  private record JumpPoint(
      @NotNull UUID id, @Nullable String name, @NotNull StarmapPosition position) {

    private boolean isNear(@NotNull List<StarmapPosition> stations) {
      return stations.stream().anyMatch(station -> station.distanceTo(position) <= NEAR_METRES);
    }
  }
}
