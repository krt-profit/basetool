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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.hangar.api.ExistingShips;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FleetFlights;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownFleet;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.GoneShips;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Answers {@link GoneShips}. What a reader sees stays the same, so no counter moves and nobody is
 * told.
 */
@Slf4j
@Service
@RequiredArgsConstructor
class GoneMissionShips implements GoneShips {

  private final MissionRouteRepository routes;
  private final FleetFlights flights;
  private final ExistingShips hangar;
  private final TransactionTemplate transaction;

  @Override
  public int forget(@NotNull Consumer<RuntimeException> failed) {
    // The fleets are read before the hangar, so a ship missing there has left it.
    Map<UUID, Set<UUID>> named = shipsByRoute();
    Set<UUID> gone = goneOf(named.values());
    return (int)
        named.entrySet().stream()
            .filter(route -> route.getValue().stream().anyMatch(gone::contains))
            .filter(route -> tryRoute(route.getKey(), gone, failed))
            .count();
  }

  @NotNull
  private Map<UUID, Set<UUID>> shipsByRoute() {
    return Stream.concat(
            routes.findFleets().stream().map(StoredFleet::flown), flights.fleets().stream())
        .collect(
            Collectors.groupingBy(
                FlownFleet::routeId,
                Collectors.flatMapping(FlownFleet::hangarShips, Collectors.toSet())));
  }

  @NotNull
  private Set<UUID> goneOf(@NotNull Collection<Set<UUID>> named) {
    Set<UUID> ships =
        named.stream().flatMap(Set::stream).collect(Collectors.toCollection(HashSet::new));
    if (!ships.isEmpty()) {
      ships.removeAll(hangar.findExistingIds(Set.copyOf(ships)));
    }
    return ships;
  }

  private boolean tryRoute(
      @NotNull UUID routeId, @NotNull Set<UUID> gone, @NotNull Consumer<RuntimeException> failed) {
    try {
      return Boolean.TRUE.equals(transaction.execute(_ -> forgetIn(routeId, gone)));
    } catch (RuntimeException e) {
      log.warn("Mission route {} could not forget the ships that left the hangar.", routeId, e);
      failed.accept(e);
      return false;
    }
  }

  /** Locks the route before its flight, as every other write to both does. */
  private boolean forgetIn(@NotNull UUID routeId, @NotNull Set<UUID> gone) {
    boolean planned = routes.lock(routeId).filter(route -> forgetIn(route, gone)).isPresent();
    return flights.forgetShips(routeId, gone) || planned;
  }

  private boolean forgetIn(@NotNull MissionRoute route, @NotNull Set<UUID> gone) {
    List<FleetMember> fleet = route.getFleet();
    List<FleetMember> kept = fleet.stream().map(member -> member.without(gone)).toList();
    return !kept.equals(fleet) && routes.replaceFleet(route.getId(), kept) > 0;
  }
}
