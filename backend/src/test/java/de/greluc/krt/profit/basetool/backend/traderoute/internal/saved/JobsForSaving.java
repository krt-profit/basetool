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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.saved;

import static org.awaitility.Awaitility.await;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteTask;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteWork;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Lets the running application's jobs find a given route. */
public final class JobsForSaving {

  public static final String DATA_VERSION = "2954-06-15T12:00:00Z/4711";
  public static final RouteRequest REQUEST = RouteWorld.request(3, true);
  public static final List<RouteJobShip> SHIPS =
      List.of(
          new RouteJobShip(
              new UUID(1, 1), null, 96, new RouteShipValues(96, List.of(), false, null), null));

  private JobsForSaving() {}

  /** Starts a job that finds a route and waits for its end. */
  public static RouteBase ended(RouteJobs jobs, JobOwner owner, TradeRoute route) {
    return ended(jobs, owner, route, REQUEST, SHIPS);
  }

  /** Starts a job of some ships that finds a route and waits for its end. */
  public static RouteBase ended(
      RouteJobs jobs,
      JobOwner owner,
      TradeRoute route,
      RouteRequest request,
      List<RouteJobShip> ships) {
    return new RouteBase(
        ended(
            jobs,
            owner,
            TradeRouteResult.ofRoutes(DATA_VERSION, Instant.EPOCH, List.of(route)),
            request,
            ships),
        0);
  }

  /** Starts a job that finds why there is no route and waits for its end. */
  public static UUID refused(RouteJobs jobs, JobOwner owner, TradeRouteProblemCode refusal) {
    return ended(
        jobs,
        owner,
        TradeRouteResult.refused(DATA_VERSION, Instant.EPOCH, refusal),
        REQUEST,
        SHIPS);
  }

  /** Starts an edit step that keeps a slot of its lane until it is let go. */
  public static void occupying(RouteJobs jobs, JobOwner owner, BooleanSupplier letGo) {
    jobs.start(
        new RouteTask(
            RouteJobKind.REPLAN,
            2,
            UUID.randomUUID().toString(),
            Instant.MAX,
            REQUEST,
            SHIPS,
            0,
            (_, stopped) -> {
              while (!letGo.getAsBoolean() && !stopped.getAsBoolean()) {
                Thread.onSpinWait();
              }
              return new RouteWork.Outcome(
                  TradeRouteResult.ofRoutes(DATA_VERSION, Instant.EPOCH, List.of()),
                  true,
                  Instant.MAX);
            }),
        owner);
  }

  private static UUID ended(
      RouteJobs jobs,
      JobOwner owner,
      TradeRouteResult result,
      RouteRequest request,
      List<RouteJobShip> ships) {
    RouteWork work = (_, _) -> new RouteWork.Outcome(result, true, Instant.MAX);
    UUID job =
        jobs.start(
                new RouteTask(
                    RouteJobKind.REPLAN,
                    2,
                    UUID.randomUUID().toString(),
                    Instant.MAX,
                    request,
                    ships,
                    0,
                    work),
                owner)
            .id();
    await().pollInSameThread().until(() -> jobs.read(job, owner).status().isEnded());
    return job;
  }
}
