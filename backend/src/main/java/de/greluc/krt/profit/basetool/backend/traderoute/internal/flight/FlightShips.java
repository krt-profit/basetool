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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteShipResolver;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/** Compares the frozen ships of a flight with the member's hangar (REQ-TRADE-133). */
@Component
@RequiredArgsConstructor
class FlightShips {

  private final RouteShipResolver resolver;

  /**
   * Finds the ships that are gone or changed; a ship that cannot fly any more counts as changed.
   */
  @NotNull
  Today today(@NotNull Flight flight) {
    List<RouteShipEntry> entries = flight.getPlan().getRequest().ships();
    Set<UUID> owned = resolver.ownedShips(entries, flight.getUserId());
    Set<Integer> gone = new HashSet<>();
    Set<Integer> changed = new HashSet<>();
    int ship = 0;
    for (RouteShipEntry entry : entries) {
      Set<Integer> positions = positionsOf(ship, entry);
      if (entry.hangarShipId() != null) {
        if (!owned.contains(entry.hangarShipId())) {
          gone.addAll(positions);
        } else if (isChanged(entry, flight.getShips().get(ship), flight.getUserId())) {
          changed.addAll(positions);
        }
      }
      ship += entry.ships();
    }
    return new Today(gone, changed);
  }

  @NotNull
  private static Set<Integer> positionsOf(int first, @NotNull RouteShipEntry entry) {
    return Set.copyOf(IntStream.range(first, first + entry.ships()).boxed().toList());
  }

  private boolean isChanged(
      @NotNull RouteShipEntry entry, @NotNull RouteJobShip frozen, @NotNull UUID memberId) {
    try {
      return !resolver
          .describe(List.of(entry), memberId)
          .getFirst()
          .values()
          .equals(frozen.values());
    } catch (TradeRouteProblemException _) {
      return true;
    }
  }

  /**
   * Reads what the member's ships can do today; a ship that is gone keeps its frozen values.
   *
   * @param flight the flight
   * @return the ships in the order of the request
   * @throws TradeRouteProblemException when a ship cannot fly a trade route any more
   */
  @NotNull
  @Unmodifiable
  List<RouteJobShip> readToday(@NotNull Flight flight) {
    List<RouteShipEntry> entries = flight.getPlan().getRequest().ships();
    Set<UUID> owned = resolver.ownedShips(entries, flight.getUserId());
    List<RouteJobShip> ships = new ArrayList<>(flight.getShips());
    int ship = 0;
    for (RouteShipEntry entry : entries) {
      if (entry.hangarShipId() != null && owned.contains(entry.hangarShipId())) {
        ships.set(ship, resolver.describe(List.of(entry), flight.getUserId()).getFirst());
      }
      ship += entry.ships();
    }
    return List.copyOf(ships);
  }

  /**
   * What became of the ships of a flight, by their numbers.
   *
   * @param gone the hangar ships the member no longer has
   * @param changed those whose loadout gives other values than the flight counts with
   */
  record Today(
      @NotNull @Unmodifiable Set<Integer> gone, @NotNull @Unmodifiable Set<Integer> changed) {

    /** Copies the sets. */
    Today {
      gone = Set.copyOf(gone);
      changed = Set.copyOf(changed);
    }
  }
}
