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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Hands out the routes of a member's ended jobs. */
@Component
@RequiredArgsConstructor
public class JobRoutes {

  private final RouteJobs jobs;

  /**
   * Reads one route of a job.
   *
   * @param base names the job and the route in it
   * @param owner who asks
   * @return the route with what it was computed from
   * @throws TradeRouteProblemException with {@code TRADE_ROUTE_JOB_EXPIRED} when the owner has no
   *     such job, or {@code TRADE_ROUTE_BASE_NOT_USABLE} when it has no such route or goes on
   */
  @NotNull
  public JobRoute read(@NotNull RouteBase base, @NotNull JobOwner owner) {
    if (base.jobId() == null || base.routeIndex() == null) {
      throw notUsable();
    }
    RouteJob job = jobs.read(base.jobId(), owner);
    TradeRouteResult result = job.result();
    if (!job.kind().yieldsRoutes()
        || !job.status().isEnded()
        || result == null
        || base.routeIndex() >= result.routes().size()) {
      throw notUsable();
    }
    return new JobRoute(
        job.request(), job.ships(), result.routes().get(base.routeIndex()), result.dataVersion());
  }

  @NotNull
  private static TradeRouteProblemException notUsable() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE, "error.traderoute.edit.base");
  }
}
