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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradeShipLoadoutDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadoutCounting;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteLoadoutKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipLoadout;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * What a client sees of the member's loadouts in the route tool (REQ-LXCH-010). No capability lets
 * a client read loadouts, so every hangar ship counts with its default one.
 */
@Component
@RequiredArgsConstructor
class TradeRouteLoadouts {

  private static final RouteShipLoadout FACTORY =
      new RouteShipLoadout(RouteLoadoutKind.DEFAULT, null);

  private final ExchangeGate gate;

  /**
   * Chooses the loadout a hangar ship counts with.
   *
   * @param asked the loadout the client names, or {@code null}
   * @return the default loadout
   * @throws de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException when the
   *     client names a loadout it may not read
   */
  @NotNull
  RouteShipLoadout chosen(@Nullable ExchangeTradeShipLoadoutDto asked) {
    if (asked != null && asked.kind() != RouteLoadoutKind.DEFAULT) {
      throw gate.furtherScopeMissing();
    }
    return FACTORY;
  }

  /**
   * Shows the loadout an entry of a ship list counts with.
   *
   * @param hangarShip whether the entry is a hangar ship
   * @return the default loadout of a hangar ship, or {@code null} for a ship type
   */
  @Nullable
  RouteShipLoadout shown(boolean hangarShip) {
    return hangarShip ? FACTORY : null;
  }

  /**
   * Tells whether a client may see the figures of a route the member keeps.
   *
   * @param route the saved route or flight
   * @return {@code false} when a stored loadout counts in it
   */
  boolean isShowable(@NotNull LoadoutCounting route) {
    return !route.loadoutCounting();
  }

  /**
   * Refuses a route in which a stored loadout counts.
   *
   * @param <T> what kind of route
   * @param route the saved route or flight
   * @return the same route
   * @throws de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException when the
   *     client may not read the loadout
   */
  @NotNull
  <T extends LoadoutCounting> T requireShowable(@NotNull T route) {
    if (!isShowable(route)) {
      throw gate.furtherScopeMissing();
    }
    return route;
  }

  /**
   * Refuses a job in which a stored loadout counts, such as one activated while a saved route was
   * opened.
   *
   * @param job the started job
   * @return the same job
   * @throws de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException when the
   *     client may not read the loadout
   */
  @NotNull
  RouteJob requireShowable(@NotNull RouteJob job) {
    if (!isDefaultsOnly(job)) {
      throw gate.furtherScopeMissing();
    }
    return job;
  }

  /**
   * Keeps the request a step takes over from its base on what the client may read: a hangar ship of
   * an opened route follows its active loadout, which the member may change meanwhile.
   *
   * @param request the request of the base
   * @return the same request with the default loadout of every hangar ship
   */
  @NotNull
  RouteRequest pinned(@NotNull RouteRequest request) {
    return request.withShips(
        request.ships().stream().map(TradeRouteLoadouts::withDefaultLoadout).toList());
  }

  @NotNull
  private static RouteShipEntry withDefaultLoadout(@NotNull RouteShipEntry ship) {
    return ship.hangarShipId() == null
        ? ship
        : new RouteShipEntry(
            null,
            ship.count(),
            ship.hangarShipId(),
            ship.quantumDriveId(),
            ship.reservedScu(),
            ship.startingCapital(),
            FACTORY,
            null);
  }

  /**
   * Tells whether no stored loadout counts in a job.
   *
   * @param job the job
   * @return {@code true} when every hangar ship counts with its default loadout
   */
  static boolean isDefaultsOnly(@NotNull RouteJob job) {
    return job.ships().stream()
        .allMatch(ship -> ship.loadout() == null || ship.loadout().loadoutId() == null);
  }
}
