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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteShipResolver;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Compares the frozen ships of a flight with the member's hangar, or with what the units of the
 * mission fly (REQ-TRADE-133).
 */
@Component
@RequiredArgsConstructor
class FlightShips {

  private final RouteShipResolver resolver;
  private final MissionFlightDesk missions;

  /**
   * Finds the ships of a member's own flight that are gone or changed; a ship that cannot fly any
   * more counts as changed.
   */
  @NotNull
  Today today(@NotNull Flight flight) {
    UUID memberId = flight.pilotId();
    List<RouteShipEntry> entries = flight.getPlan().getRequest().ships();
    Set<UUID> owned = resolver.ownedShips(entries, memberId);
    Set<Integer> gone = new HashSet<>();
    Set<Integer> changed = new HashSet<>();
    int ship = 0;
    for (RouteShipEntry entry : entries) {
      Set<Integer> positions = positionsOf(ship, entry);
      if (entry.hangarShipId() != null) {
        if (!owned.contains(entry.hangarShipId())) {
          gone.addAll(positions);
        } else if (isChanged(entry, flight.getShips().get(ship), memberId)) {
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
          .performsLike(frozen.values());
    } catch (TradeRouteProblemException _) {
      return true;
    }
  }

  /**
   * Reads what the ships can do today; a ship that is gone keeps its frozen values.
   *
   * @param flight the flight
   * @param memberId who asks
   * @return the ships and the request that counts with them
   * @throws TradeRouteProblemException when a ship cannot fly a trade route any more
   */
  @NotNull
  Taken readToday(@NotNull Flight flight, @NotNull UUID memberId) {
    return flight.isOfMission() ? ofUnits(flight, memberId) : ofHangar(flight);
  }

  @NotNull
  private Taken ofUnits(@NotNull Flight flight, @NotNull UUID memberId) {
    RouteRequest request = flight.getPlan().getRequest();
    List<RouteShipEntry> entries = new ArrayList<>(request.ships());
    List<RouteJobShip> ships = new ArrayList<>(flight.getShips());
    List<MissionFlightDesk.ShipToday> units =
        missions.shipsToday(flight.flownRouteId(), flight.getFleet(), flight.getShips());
    for (int ship = 0; ship < units.size(); ship++) {
      RouteShipValues values = units.get(ship).values();
      if (values != null) {
        RouteShipEntry today = entries.get(ship).withValues(values);
        RouteShipEntry entry = today.quantumDriveId() == null ? today : today.withoutOwnDrive();
        entries.set(ship, entry);
        ships.set(ship, resolver.describe(List.of(entry), memberId).getFirst());
      }
    }
    return new Taken(ships, request.withShips(entries));
  }

  @NotNull
  private Taken ofHangar(@NotNull Flight flight) {
    RouteRequest request = flight.getPlan().getRequest();
    List<RouteShipEntry> entries = request.ships();
    Set<UUID> owned = resolver.ownedShips(entries, flight.pilotId());
    List<RouteJobShip> ships = new ArrayList<>(flight.getShips());
    int ship = 0;
    for (RouteShipEntry entry : entries) {
      if (entry.hangarShipId() != null && owned.contains(entry.hangarShipId())) {
        ships.set(ship, resolver.describe(List.of(entry), flight.pilotId()).getFirst());
      }
      ship += entry.ships();
    }
    return new Taken(ships, request);
  }

  /**
   * The present ships of a flight.
   *
   * @param ships what the route counts with now
   * @param request the request that says so
   */
  record Taken(@NotNull @Unmodifiable List<RouteJobShip> ships, @NotNull RouteRequest request) {

    /** Copies the list. */
    Taken {
      ships = List.copyOf(ships);
    }
  }

  /**
   * What became of the ships of a flight, by their numbers.
   *
   * @param gone the hangar ships that no longer fly
   * @param changed those whose loadout gives other values than the flight counts with
   */
  record Today(
      @NotNull @Unmodifiable Set<Integer> gone, @NotNull @Unmodifiable Set<Integer> changed) {

    /** Copies the sets. */
    Today {
      gone = Set.copyOf(gone);
      changed = Set.copyOf(changed);
    }

    /**
     * Reads the numbers off the units of a mission flight.
     *
     * @param units one entry per ship
     * @return what became of them
     */
    @NotNull
    static Today of(@NotNull List<MissionFlightDesk.ShipToday> units) {
      return new Today(
          positionsOf(units, MissionFlightDesk.ShipToday::gone),
          positionsOf(units, MissionFlightDesk.ShipToday::changed));
    }

    @NotNull
    private static Set<Integer> positionsOf(
        @NotNull List<MissionFlightDesk.ShipToday> units,
        @NotNull Predicate<MissionFlightDesk.ShipToday> wanted) {
      return IntStream.range(0, units.size())
          .filter(position -> wanted.test(units.get(position)))
          .boxed()
          .collect(Collectors.toUnmodifiableSet());
    }
  }
}
