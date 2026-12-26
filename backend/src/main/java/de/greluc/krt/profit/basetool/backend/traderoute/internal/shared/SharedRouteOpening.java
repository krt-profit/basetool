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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.shared;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.OtherShips;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEcho;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteReopening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.StoredRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Opens shared routes for any member and stores nothing (REQ-TRADE-091). */
@Service
@RequiredArgsConstructor
public class SharedRouteOpening {

  private final ShareLookup lookup;
  private final SharedRouteService routes;
  private final RouteReopening reopening;
  private final OtherShips otherShips;

  /**
   * Computes a shared route anew on its stops with the recipient's own stop times.
   *
   * @param recipient the member who opens it and the channel the job is started through
   * @param code the code as typed; every call costs one lookup
   * @return the route's name and the job
   * @throws NotFoundException when the code opens no route
   * @throws TradeRouteProblemException when the recipient's budget is used up or the fast lane has
   *     no room
   */
  @NotNull
  public SharedRouteOpened open(@NotNull JobOwner recipient, @Nullable String code) {
    return open(recipient, code, List.of());
  }

  /**
   * Computes a shared route on its stops with the recipient's own stop times and ships.
   *
   * @param recipient the member who opens it and the channel the job is started through
   * @param code the code as typed; every call costs one lookup
   * @param ships the ships to count with, empty for the shared ones
   * @return the route's name and the job
   * @throws NotFoundException when the code opens no route
   * @throws TradeRouteProblemException when a ship names nothing the recipient may use, the
   *     recipient's budget is used up or the fast lane has no room
   */
  @NotNull
  public SharedRouteOpened open(
      @NotNull JobOwner recipient, @Nullable String code, @NotNull List<RouteShipEntry> ships) {
    OpenedShare share = shareOf(code, recipient.memberId());
    SharedRouteService.Shared route = routes.read(share.target().id());
    return new SharedRouteOpened(
        route.name(),
        share.code().value(),
        route.sharedAt(),
        reopening.reopen(on(route.stored(), ships, recipient), recipient, RouteEcho.FULL).job());
  }

  @NotNull
  private StoredRoute on(
      @NotNull StoredRoute shared,
      @NotNull List<RouteShipEntry> ships,
      @NotNull JobOwner recipient) {
    return ships.isEmpty()
        ? shared
        : new StoredRoute(
            shared.id(),
            shared.contentVersion(),
            otherShips.on(shared.content(), ships, recipient.memberId()));
  }

  /**
   * Reads what a shared route consists of, to copy it elsewhere.
   *
   * @param memberId the member who opens the code
   * @param code the code as typed; every call costs one lookup
   * @return its content
   * @throws NotFoundException when the code opens no route
   */
  @NotNull
  public RouteContent contentOf(@NotNull UUID memberId, @NotNull String code) {
    return routes.read(shareOf(code, memberId).target().id()).stored().content();
  }

  @NotNull
  private OpenedShare shareOf(@Nullable String code, @NotNull UUID memberId) {
    OpenedShare share = lookup.open(code, memberId);
    if (share.target().kind() != ShareKind.ROUTE) {
      throw SharedRouteService.missing();
    }
    return share;
  }
}
