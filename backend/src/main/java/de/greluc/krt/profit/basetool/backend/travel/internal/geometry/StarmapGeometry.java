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
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelTerminalFacts;
import de.greluc.krt.profit.basetool.backend.kernel.CanonicalDigest;
import de.greluc.krt.profit.basetool.backend.travel.api.Avoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosedTunnel;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import de.greluc.krt.profit.basetool.backend.travel.api.Detour;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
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
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The geometry of every placed starmap object, by star system (REQ-TRADE-043). */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class StarmapGeometry implements TravelGeometry {

  private final String version;
  private final SystemGraph systemGraph;
  private final SystemWays ways;
  private final LegEnds ends;
  private final List<UUID> terminalIds;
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
        new SystemWays(systems, new OrbitDistances(facts.orbitDistances())),
        new LegEnds(facts),
        facts.terminals().stream().map(TravelTerminalFacts::terminalId).toList(),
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

  @Nullable
  @Override
  public TravelObjectKind kindOf(@NotNull UUID starmapObjectId) {
    return ends.kindOf(starmapObjectId);
  }

  @Nullable
  @Override
  public UUID groundOf(@NotNull UUID starmapObjectId) {
    return ends.groundOf(starmapObjectId);
  }

  @Nullable
  @Override
  public UUID bodyNear(@NotNull UUID starmapObjectId, double within) {
    return ends.bodyNear(starmapObjectId, within);
  }

  @NotNull
  @Override
  public TravelLeg leg(
      @NotNull TravelPlace from, @NotNull TravelPlace to, @NotNull TravelConditions conditions) {
    LegEnd start = ends.of(from);
    LegEnd end = ends.of(to);
    Closures closures = Closures.of(conditions, systemGraph, ends);
    Set<ClosureReason> closedEnds =
        Stream.of(start, end)
            .flatMap(place -> Stream.ofNullable(closureOf(place, closures)))
            .collect(Collectors.toSet());
    if (!closedEnds.isEmpty()) {
      return new TravelLeg.Unreachable(start.point(), end.point(), closedEnds);
    }
    UUID startSystem = start.starSystemId();
    UUID endSystem = end.starSystemId();
    if (startSystem != null && endSystem != null) {
      SystemReach reach = SystemReach.from(systemGraph, closures, startSystem);
      if (!reach.isJoinedTo(endSystem)) {
        return new TravelLeg.Unknown(start.point(), end.point(), TravelGap.NO_TUNNEL);
      }
      if (!reach.isOpenTo(endSystem)) {
        return new TravelLeg.Unreachable(
            start.point(),
            end.point(),
            SystemReach.closuresBetween(systemGraph, closures, startSystem, endSystem));
      }
    }
    return switch (wayBetween(start, end, conditions.drives(), closures)) {
      case WaySearch.Blocked(TravelGap gap) ->
          new TravelLeg.Unknown(start.point(), end.point(), gap);
      case WaySearch.Found found -> known(found.best(), start, end, conditions.drives(), closures);
    };
  }

  @NotNull
  @Override
  public Set<UUID> avoidedTerminals(@NotNull Avoidances avoided) {
    Closures closures =
        Closures.of(TravelConditions.WITHOUT_SHIP.withAvoided(avoided), systemGraph, ends);
    return terminalIds.stream()
        .filter(
            terminal -> closureOf(ends.of(new TravelPlace.Terminal(terminal)), closures) != null)
        .collect(Collectors.toUnmodifiableSet());
  }

  @NotNull
  @Override
  public List<UUID> unreachableSystems(
      @NotNull List<UUID> starSystemIds, @NotNull TravelConditions conditions) {
    Closures closures = Closures.of(conditions, systemGraph, ends);
    UUID first =
        starSystemIds.stream()
            .filter(system -> closures.ofPlace(system, null, null) == null)
            .findFirst()
            .orElse(null);
    return starSystemIds.stream()
        .distinct()
        .filter(system -> first == null || !reachEachOther(first, system, closures))
        .toList();
  }

  private boolean reachEachOther(
      @NotNull UUID first, @NotNull UUID second, @NotNull Closures closures) {
    return SystemReach.from(systemGraph, closures, first).isOpenTo(second)
        && SystemReach.from(systemGraph, closures, second).isOpenTo(first);
  }

  @NotNull
  private TravelLeg known(
      @NotNull LegPath path,
      @NotNull LegEnd from,
      @NotNull LegEnd to,
      @NotNull List<QuantumDrive> drives,
      @NotNull Closures closures) {
    return new TravelLeg.Known(
        path.points(),
        path.sections(),
        straightMetres(from, to),
        slowestSeconds(path, drives),
        path.estimates(),
        detourOf(path, from, to, drives, closures));
  }

  @NotNull
  private WaySearch wayBetween(
      @NotNull LegEnd from,
      @NotNull LegEnd to,
      @NotNull List<QuantumDrive> drives,
      @NotNull Closures closures) {
    return areInDifferentSystems(from, to)
        ? new TunnelRoute(systemGraph, ends, ways, times, drives, closures).between(from, to)
        : ways.between(
            from, to, drives.stream().map(times::paceOf).toList(), closures::isOpenWaypoint);
  }

  @Nullable
  private Detour detourOf(
      @NotNull LegPath path,
      @NotNull LegEnd from,
      @NotNull LegEnd to,
      @NotNull List<QuantumDrive> drives,
      @NotNull Closures closures) {
    if (closures.isEmpty()
        || !areInDifferentSystems(from, to)
        || !(wayBetween(from, to, drives, Closures.none()) instanceof WaySearch.Found found)) {
      return null;
    }
    LegPath free = found.best();
    List<ClosedTunnel> closed = new ArrayList<>();
    for (PathSection section : free.sections()) {
      if (section instanceof PathSection.Crossing crossing) {
        JumpConnection connection = crossing.connection();
        ClosureReason reason = closures.ofTunnel(connection);
        if (reason != null) {
          closed.add(new ClosedTunnel(connection, reason));
        }
      }
    }
    if (closed.isEmpty()) {
      return null;
    }
    Double seconds = slowestSeconds(path, drives);
    Double freeSeconds = slowestSeconds(free, drives);
    return new Detour(
        closed,
        seconds == null || freeSeconds == null ? null : seconds - freeSeconds,
        path.metres() - free.metres());
  }

  @Nullable
  private Double slowestSeconds(@NotNull LegPath path, @NotNull List<QuantumDrive> drives) {
    return drives.stream()
        .map(drive -> times.seconds(path.sections(), drive))
        .max(Comparator.naturalOrder())
        .orElse(null);
  }

  @Nullable
  private static ClosureReason closureOf(@NotNull LegEnd end, @NotNull Closures closures) {
    return closures.ofPlace(end.starSystemId(), end.orbitId(), end.placeId());
  }

  @Nullable
  private static Double straightMetres(@NotNull LegEnd from, @NotNull LegEnd to) {
    return from.position() == null
            || to.position() == null
            || from.sharesStandInWith(to)
            || areInDifferentSystems(from, to)
        ? null
        : Math.max(
            0,
            from.position().distanceTo(to.position()) - from.surfaceRadius() - to.surfaceRadius());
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
    return ways.spaceOf(starSystemId);
  }
}
