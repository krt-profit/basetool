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

import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.JumpPace;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** Finds the way between two places of one star system (REQ-TRADE-010, REQ-TRADE-012). */
@RequiredArgsConstructor
final class SystemWays {

  private final Map<UUID, SystemSpace> systems;
  private final OrbitDistances orbitDistances;

  /**
   * Finds the fastest way, or without a ship the shortest one.
   *
   * @param from where it starts
   * @param to where it leads, in the same star system
   * @param paces the pace of each ship, or none
   * @param isOpenWaypoint tells which objects a jump may go over
   * @return the ways no other one beats, or what is missing for one
   */
  @NotNull
  WaySearch between(
      @NotNull LegEnd from,
      @NotNull LegEnd to,
      @NotNull List<JumpPace> paces,
      @NotNull Predicate<UUID> isOpenWaypoint) {
    if (from.isSamePlaceAs(to)) {
      return WaySearch.Found.of(LegPath.at(from.point()));
    }
    if (from.position() == null
        || to.position() == null
        || from.starSystemId() == null
        || from.sharesStandInWith(to)) {
      Double metres = orbitDistances.metresBetween(from.orbitId(), to.orbitId());
      return metres == null
          ? new WaySearch.Blocked(TravelGap.NO_DISTANCE)
          : WaySearch.Found.of(
              LegPath.direct(
                  from, to, new PathSection.Jump(metres), Set.of(TravelEstimate.ORBIT_DISTANCE)));
    }
    if (from.ground() != null && from.ground().equals(to.ground())) {
      return WaySearch.Found.of(
          LegPath.direct(
              from,
              to,
              new PathSection.Arc(from.ground().arcMetres(from.position(), to.position())),
              Set.of(TravelEstimate.SURFACE_ARC)));
    }
    Set<TravelEstimate> estimates = EnumSet.noneOf(TravelEstimate.class);
    if (from.positionedBy() != null || to.positionedBy() != null) {
      estimates.add(TravelEstimate.SURROUNDING_POSITION);
    }
    if (from.isBodyCentre() || to.isBodyCentre()) {
      estimates.add(TravelEstimate.BODY_CENTRE);
    }
    List<List<Waypoint>> ways =
        JumpRoute.between(
            spaceOf(from.starSystemId()),
            isOpenWaypoint,
            from.position(),
            from.ground(),
            to.position(),
            to.ground(),
            paces);
    return ways.isEmpty()
        ? new WaySearch.Blocked(TravelGap.NO_PATH)
        : new WaySearch.Found(
            ways.stream()
                .map(over ->
                    LegPath.over(
                            from.point(),
                            from.position(),
                            over,
                            to.point(),
                            to.position(),
                            estimates)
                        .betweenSurfaces(from.surfaceRadius(), to.surfaceRadius()))
                .toList());
  }

  /**
   * Returns what stands and lies in a star system.
   *
   * @param starSystemId the system
   * @return its obstacles and waypoints, none for a system without a placed object
   */
  @NotNull
  SystemSpace spaceOf(@NotNull UUID starSystemId) {
    return systems.getOrDefault(starSystemId, SystemSpace.EMPTY);
  }
}
