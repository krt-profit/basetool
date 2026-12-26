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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.channel;

import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadouts;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteLoadoutKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Tells in which stored routes a stored loadout of the member counts (REQ-LXCH-010). */
@Component
@RequiredArgsConstructor
class CountingLoadouts {

  private final StoredLoadouts loadouts;

  /**
   * Looks at some stored routes with one read of the hangar.
   *
   * @param routes the contents that will be asked about
   * @param memberId the member the routes belong to
   * @return whether a stored loadout counts in one of them, by the choice of its request today or
   *     in its snapshot
   */
  @NotNull
  Predicate<RouteContent> in(@NotNull Collection<RouteContent> routes, @NotNull UUID memberId) {
    Set<UUID> marked =
        loadouts.withActiveLoadout(
            routes.stream()
                .flatMap(CountingLoadouts::shipsFlyingTheirActiveOne)
                .collect(Collectors.toUnmodifiableSet()),
            memberId);
    return route ->
        namesOne(route)
            || countedOne(route)
            || shipsFlyingTheirActiveOne(route).anyMatch(marked::contains);
  }

  private static boolean namesOne(@NotNull RouteContent route) {
    return route.getRequest().ships().stream()
        .anyMatch(
            ship -> ship.loadout() != null && ship.loadout().kind() == RouteLoadoutKind.STORED);
  }

  private static boolean countedOne(@NotNull RouteContent route) {
    return route.getShips().stream()
        .anyMatch(ship -> ship.loadout() != null && ship.loadout().loadoutId() != null);
  }

  @NotNull
  private static Stream<UUID> shipsFlyingTheirActiveOne(@NotNull RouteContent route) {
    return route.getRequest().ships().stream()
        .filter(ship -> ship.loadout() == null || ship.loadout().kind() == RouteLoadoutKind.ACTIVE)
        .map(RouteShipEntry::hangarShipId)
        .flatMap(Stream::ofNullable);
  }
}
