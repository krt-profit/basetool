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
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The geometry of every placed starmap object, by star system (REQ-TRADE-043). */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class StarmapGeometry implements TravelGeometry {

  private final String version;
  private final SystemGraph systemGraph;
  private final Map<UUID, SystemSpace> systems;
  private final LegEnds ends;
  private final OrbitDistances orbitDistances;
  private final TravelTimes times;

  /**
   * Builds the geometry of a state of the data. An object without a position or a star system
   * neither obstructs a jump nor serves as a waypoint.
   *
   * @param facts the data
   * @param times times the way along a path
   * @return the geometry
   */
  @NotNull
  public static StarmapGeometry of(
      @NotNull TravelCatalogueFacts facts, @NotNull TravelTimes times) {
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
                SystemSpace.of(
                    obstacles.getOrDefault(id, List.of()), waypoints.getOrDefault(id, List.of())));
      }
    }
    return new StarmapGeometry(
        HexFormat.of().formatHex(CanonicalDigest.of(List.of(facts, times))),
        facts.systemGraph(),
        systems,
        new LegEnds(facts),
        new OrbitDistances(facts.orbitDistances()),
        times);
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

  @NotNull
  @Override
  public TravelLeg leg(
      @NotNull TravelPlace from, @NotNull TravelPlace to, @NotNull TravelConditions conditions) {
    LegEnd start = ends.of(from);
    LegEnd end = ends.of(to);
    return switch (pathBetween(start, end)) {
      case WaySearch.Blocked(TravelGap gap) ->
          new TravelLeg.Unknown(start.point(), end.point(), gap);
      case LegPath path ->
          new TravelLeg.Known(
              path.points(),
              path.sections(),
              straightMetres(start, end),
              conditions.drives().stream()
                  .map(drive -> times.seconds(path.sections(), drive))
                  .max(Comparator.naturalOrder())
                  .orElse(null),
              path.estimates());
    };
  }

  @NotNull
  private WaySearch pathBetween(@NotNull LegEnd from, @NotNull LegEnd to) {
    if (from.point().equals(to.point())) {
      return new LegPath(List.of(from.point()), List.of(), Set.of());
    }
    if (areInDifferentSystems(from, to)) {
      return new WaySearch.Blocked(TravelGap.NO_DISTANCE);
    }
    if (from.position() == null || to.position() == null || from.starSystemId() == null) {
      Double metres = orbitDistances.metresBetween(from.orbitId(), to.orbitId());
      return metres == null
          ? new WaySearch.Blocked(TravelGap.NO_DISTANCE)
          : LegPath.direct(
              from, to, new PathSection.Jump(metres), Set.of(TravelEstimate.ORBIT_DISTANCE));
    }
    if (from.ground() != null && from.ground().equals(to.ground())) {
      return LegPath.direct(
          from,
          to,
          new PathSection.Arc(from.ground().arcMetres(from.position(), to.position())),
          Set.of(TravelEstimate.SURFACE_ARC));
    }
    List<Waypoint> over =
        JumpRoute.between(
            systemOf(from.starSystemId()),
            _ -> true,
            from.position(),
            from.ground(),
            to.position(),
            to.ground());
    return over == null
        ? new WaySearch.Blocked(TravelGap.NO_PATH)
        : LegPath.over(from.point(), from.position(), over, to.point(), to.position());
  }

  @Nullable
  private static Double straightMetres(@NotNull LegEnd from, @NotNull LegEnd to) {
    return from.position() == null || to.position() == null || areInDifferentSystems(from, to)
        ? null
        : from.position().distanceTo(to.position());
  }

  private static boolean areInDifferentSystems(@NotNull LegEnd from, @NotNull LegEnd to) {
    return from.starSystemId() != null
        && to.starSystemId() != null
        && !from.starSystemId().equals(to.starSystemId());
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
