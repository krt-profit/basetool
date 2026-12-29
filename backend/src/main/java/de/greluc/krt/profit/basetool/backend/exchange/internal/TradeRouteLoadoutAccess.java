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
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteLoadoutKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipLoadout;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What one client may do with the member's loadouts in the route tool (REQ-LXCH-010). Without the
 * capability to read them every hangar ship counts with its default one.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class TradeRouteLoadoutAccess {

  private static final RouteShipLoadout FACTORY =
      new RouteShipLoadout(RouteLoadoutKind.DEFAULT, null);
  private static final RouteShipLoadout ACTIVE =
      new RouteShipLoadout(RouteLoadoutKind.ACTIVE, null);

  /** Whether the client may read the member's loadouts. */
  private final boolean readable;

  private final ExchangeGate gate;

  /**
   * Chooses the loadout a hangar ship counts with.
   *
   * @param asked the loadout the client names, or {@code null} for the preset one
   * @return the loadout
   * @throws de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException when the
   *     client names a loadout it may not read
   */
  @NotNull
  RouteShipLoadout chosen(@Nullable ExchangeTradeShipLoadoutDto asked) {
    if (asked == null) {
      return preset();
    }
    if (!readable && asked.kind() != RouteLoadoutKind.DEFAULT) {
      throw gate.furtherScopeMissing();
    }
    return new RouteShipLoadout(asked.kind(), asked.loadoutId());
  }

  /**
   * Shows the loadout an entry of a ship list counts with.
   *
   * @param ship the entry
   * @return the loadout of a hangar ship, or {@code null} for a ship type
   */
  @Nullable
  RouteShipLoadout shown(@NotNull RouteShipEntry ship) {
    if (ship.hangarShipId() == null) {
      return null;
    }
    return readable ? Objects.requireNonNullElse(ship.loadout(), ACTIVE) : FACTORY;
  }

  @NotNull
  private RouteShipLoadout preset() {
    return readable ? ACTIVE : FACTORY;
  }

  /**
   * Tells whether the client may see the figures of a route the member keeps.
   *
   * @param route the saved route or flight
   * @return {@code false} when a stored loadout counts in it that the client may not read
   */
  boolean isShowable(@NotNull LoadoutCounting route) {
    return readable || !route.loadoutCounting();
  }

  /**
   * Refuses a route in which a stored loadout counts that the client may not read.
   *
   * @param route the saved route or flight
   * @throws de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException when the
   *     client may not read the loadout
   */
  void requireShowable(@NotNull LoadoutCounting route) {
    if (!isShowable(route)) {
      throw gate.furtherScopeMissing();
    }
  }

  /**
   * Refuses a job in which a stored loadout counts that the client may not read, such as one
   * activated since the route was saved.
   *
   * @param held what counts in the job
   * @throws de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException when the
   *     client may not read the loadout
   */
  void requireShowable(@NotNull MemberHoldings held) {
    if (held.loadout() && !readable) {
      throw gate.furtherScopeMissing();
    }
  }

  /**
   * Keeps the request a step takes over from its base on what the client may read: a hangar ship of
   * an opened route follows its active loadout, which the member may change meanwhile.
   *
   * @param request the request of the base
   * @return the same request, with the default loadout of every hangar ship for a client that may
   *     read no other
   */
  @NotNull
  RouteRequest inherited(@NotNull RouteRequest request) {
    return readable
        ? request
        : request.withShips(
            request.ships().stream().map(TradeRouteLoadoutAccess::withDefaultLoadout).toList());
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
}
