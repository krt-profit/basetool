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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Turns a flown route into the plan a stored route holds, which never tells what a pilot really
 * bought or paid (REQ-TRADE-148).
 */
@Component
@RequiredArgsConstructor
public class RouteWriteBack {

  private final FlightReplanning planning;

  /**
   * Plans the cargo of a flown route anew on today's data. The caller holds no transaction.
   *
   * @param flown the route as it was flown
   * @param owner who stores it
   * @return the same request and ships with the new plan
   * @throws TradeRouteProblemException with {@code TRADE_ROUTE_FLIGHT_NOT_PLANNABLE} when today's
   *     data plans no cargo for its stops, or when the member's job budget is used up
   */
  @NotNull
  public RouteContent planOf(@NotNull RouteContent flown, @NotNull JobOwner owner) {
    return withCargo(
        planning
            .planWhole(flown, owner)
            .map(result ->
                new RouteContent(
                    flown.getRequest(),
                    flown.getShips(),
                    result.routes().getFirst(),
                    result.dataVersion()))
            .orElseThrow(RouteWriteBack::notPlannable));
  }

  /**
   * Refuses a plan that carries nothing, which would replace a stored route by an empty one.
   *
   * @param plan the plan
   * @return the plan
   * @throws TradeRouteProblemException with {@code TRADE_ROUTE_FLIGHT_NOT_PLANNABLE} when it has no
   *     cargo
   */
  @NotNull
  RouteContent withCargo(@NotNull RouteContent plan) {
    if (plan.getRoute().lots().isEmpty()) {
      throw notPlannable();
    }
    return plan;
  }

  @NotNull
  private static TradeRouteProblemException notPlannable() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_NOT_PLANNABLE,
        "error.traderoute.flight.notStorable");
  }
}
