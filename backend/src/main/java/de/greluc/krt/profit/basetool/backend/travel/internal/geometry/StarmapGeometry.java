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

import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectFacts;
import de.greluc.krt.profit.basetool.backend.kernel.CanonicalDigest;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** The geometry of every placed starmap object, by star system (REQ-TRADE-043). */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class StarmapGeometry implements TravelGeometry {

  private final String version;
  private final SystemGraph systemGraph;
  private final Map<UUID, SystemSpace> systems;

  /**
   * Builds the geometry of a state of the data. An object without a position or a star system
   * neither obstructs a jump nor serves as a waypoint.
   *
   * @param facts the data
   * @return the geometry
   */
  @NotNull
  public static StarmapGeometry of(@NotNull TravelCatalogueFacts facts) {
    Map<UUID, List<Sphere>> obstacles = new HashMap<>();
    Map<UUID, List<Waypoint>> waypoints = new HashMap<>();
    for (TravelObjectFacts object : facts.objects()) {
      if (object.position() == null || object.starSystemId() == null) {
        continue;
      }
      Double radius = object.obstructionRadius();
      if (radius != null && radius > 0) {
        obstacles
            .computeIfAbsent(object.starSystemId(), _ -> new ArrayList<>())
            .add(new Sphere(object.id(), object.position(), radius));
      }
      if (object.waypoint()) {
        waypoints
            .computeIfAbsent(object.starSystemId(), _ -> new ArrayList<>())
            .add(new Waypoint(object.id(), object.position()));
      }
    }
    Map<UUID, SystemSpace> systems = new HashMap<>();
    for (TravelObjectFacts object : facts.objects()) {
      if (object.starSystemId() != null) {
        systems.computeIfAbsent(
            object.starSystemId(),
            id ->
                new SystemSpace(
                    obstacles.getOrDefault(id, List.of()), waypoints.getOrDefault(id, List.of())));
      }
    }
    return new StarmapGeometry(
        HexFormat.of().formatHex(CanonicalDigest.of(facts)), facts.systemGraph(), systems);
  }

  @NotNull
  @Override
  public String version() {
    return version;
  }

  @NotNull
  @Override
  public SystemGraph systemGraph() {
    return systemGraph;
  }

  /**
   * Returns what stands and lies in a star system.
   *
   * @param starSystemId the system
   * @return its obstacles and waypoints, none for a system without a placed object
   */
  @NotNull
  SystemSpace systemOf(@NotNull UUID starSystemId) {
    return systems.getOrDefault(starSystemId, SystemSpace.EMPTY);
  }
}
