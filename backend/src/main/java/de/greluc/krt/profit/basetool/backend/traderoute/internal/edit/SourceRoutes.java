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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightState;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Hands out what a stored route is made from: a route of a job or the one the member flies. */
@Component
@RequiredArgsConstructor
public class SourceRoutes {

  private final JobRoutes computed;
  private final FlightRoutes flights;

  /**
   * Reads a route as a member's or a unit's stored route keeps it, which is without stop times. A
   * flight stays locked until the caller's transaction ends, so the caller locks its own rows
   * first.
   *
   * @param source names the route
   * @param owner who asks
   * @return the request and the snapshot
   * @throws de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException when
   *     the owner has no such computed route
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the owner flies no
   *     such flight
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the flight changed
   *     since the caller saw it
   */
  @NotNull
  public RouteContent contentOf(@NotNull RouteBase source, @NotNull JobOwner owner) {
    if (!source.isFlight()) {
      return computed.contentOf(source, owner);
    }
    FlightBase flight = flights.read(source, owner);
    FlightState state = flight.state();
    return new RouteContent(
        state.request().withStopTimes(null), state.ships(), state.route(), flight.dataVersion());
  }
}
