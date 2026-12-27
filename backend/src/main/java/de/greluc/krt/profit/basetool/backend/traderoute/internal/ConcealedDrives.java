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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The ships of a mission's route whose own drive a member outside the mission's circle may not see
 * (REQ-TRADE-104). A drive chosen for the route is part of the plan and stays.
 *
 * @param entries the numbers of the ships' entries in the request
 */
public record ConcealedDrives(@NotNull @Unmodifiable Set<Integer> entries) {

  /** Conceals nothing. */
  public static final ConcealedDrives NONE = new ConcealedDrives(Set.of());

  /** Copies the numbers. */
  public ConcealedDrives {
    entries = Set.copyOf(entries);
  }

  /**
   * Finds the entries that count with a loadout: those a unit of the fleet brings one for, and
   * those whose values say so themselves, as in a route without a fleet.
   *
   * @param ships the entries of the request
   * @param withLoadout whether each unit of the fleet counts with a loadout, in the order of the
   *     entries; empty without a fleet
   * @return what to conceal
   */
  @NotNull
  public static ConcealedDrives in(
      @NotNull List<RouteShipEntry> ships, @NotNull List<Boolean> withLoadout) {
    return new ConcealedDrives(
        IntStream.range(0, ships.size())
            .filter(index ->
                (index < withLoadout.size() && withLoadout.get(index))
                    || namesLoadout(ships.get(index).values()))
            .boxed()
            .collect(Collectors.toUnmodifiableSet()));
  }

  private static boolean namesLoadout(@Nullable RouteShipValues values) {
    return values != null && values.drive() != null && values.drive().isOfLoadout();
  }

  /**
   * Keeps what a reader may not see.
   *
   * @param hidden whether the loadout of an entry is hidden from them
   * @return the rest to conceal
   */
  @NotNull
  public ConcealedDrives where(@NotNull IntPredicate hidden) {
    return new ConcealedDrives(
        entries.stream().filter(hidden::test).collect(Collectors.toUnmodifiableSet()));
  }

  /**
   * Leaves the drives out of a request, also those another drive was chosen for.
   *
   * @param request the request
   * @return the same request
   */
  @NotNull
  public RouteRequest without(@NotNull RouteRequest request) {
    List<RouteShipEntry> ships = request.ships();
    return request.withShips(
        IntStream.range(0, ships.size())
            .mapToObj(index ->
                entries.contains(index) ? ships.get(index).withoutOwnDrive() : ships.get(index))
            .toList());
  }

  /**
   * Leaves the loadouts and their drives out of what a route counts with; a drive chosen for the
   * route stays.
   *
   * @param request the request the ships belong to
   * @param ships the ships
   * @return the same ships
   */
  @NotNull
  @Unmodifiable
  public List<RouteJobShip> without(
      @NotNull RouteRequest request, @NotNull List<RouteJobShip> ships) {
    List<RouteShipEntry> asked = request.ships();
    List<Integer> entryOf =
        IntStream.range(0, asked.size())
            .boxed()
            .flatMap(index -> Collections.nCopies(asked.get(index).ships(), index).stream())
            .toList();
    return IntStream.range(0, ships.size())
        .mapToObj(position -> {
          int index = entryOf.get(position);
          return entries.contains(index)
              ? concealed(ships.get(position), asked.get(index))
              : ships.get(position);
        })
        .toList();
  }

  @NotNull
  private static RouteJobShip concealed(@NotNull RouteJobShip ship, @NotNull RouteShipEntry entry) {
    RouteJobShip told = ship.withLoadoutConcealed();
    return entry.quantumDriveId() == null ? told.withoutDrive() : told;
  }

  /**
   * Finds the concealed drives the route counts with.
   *
   * @param request the request
   * @return the numbers of the entries no other drive was chosen for
   */
  @NotNull
  @Unmodifiable
  public Set<Integer> flownIn(@NotNull RouteRequest request) {
    return entries.stream()
        .filter(index -> request.ships().get(index).quantumDriveId() == null)
        .collect(Collectors.toUnmodifiableSet());
  }
}
