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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flown;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.jetbrains.annotations.NotNull;

/** The running flights whose route another one can start from. */
public interface FlightRoutes {

  /**
   * Reads a flight.
   *
   * @param base names the flight and the route counter the caller knows
   * @param owner who asks
   * @return the flight as it stands
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the member flies no
   *     such flight
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @NotNull
  FlightBase read(@NotNull RouteBase base, @NotNull JobOwner owner);

  /**
   * Makes an edited route the route of its flight, unless the flight changed meanwhile
   * (REQ-TRADE-146).
   *
   * @param edited the flight as the edit found it
   * @param owner who asked for the edit
   * @param request the request the edit leaves the route with
   * @param result what the edit computed
   * @param wanted asked once the flight is locked; {@code false} leaves the flight as it is
   * @return the result, or the refusal when the flight changed; nothing when it was not wanted
   */
  @NotNull
  Optional<TradeRouteResult> apply(
      @NotNull EditedFlight edited,
      @NotNull JobOwner owner,
      @NotNull RouteRequest request,
      @NotNull TradeRouteResult result,
      @NotNull BooleanSupplier wanted);
}
