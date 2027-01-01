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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ShipGrids;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteTask;
import java.util.List;
import java.util.Map;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a job that opens a stored route tells its member about the ships it computes with
 * (REQ-TRADE-104).
 *
 * @param kind the kind of the job
 * @param concealed the ships whose loadout the member may not see
 * @param grids the anonymous grids for the current plan by entry, counted from zero
 */
public record RouteEcho(
    @NotNull RouteJobKind kind,
    @NotNull ConcealedDrives concealed,
    @With @NotNull @Unmodifiable Map<Integer, ShipGrids> grids) {

  /** Copies the grids. */
  public RouteEcho {
    grids = Map.copyOf(grids);
  }

  /**
   * Describes a job without a current mission fleet.
   *
   * @param kind the kind of job
   * @param concealed the ships whose loadout the member may not see
   */
  public RouteEcho(@NotNull RouteJobKind kind, @NotNull ConcealedDrives concealed) {
    this(kind, concealed, Map.of());
  }

  /** Tells everything, and the next edit can start from the job. */
  public static final RouteEcho FULL = new RouteEcho(RouteJobKind.REPLAN, ConcealedDrives.NONE);

  /**
   * Hides the concealed drives in what a job answers with; the computation keeps them.
   *
   * @param task the job's task
   * @return the task to start
   */
  @NotNull
  RouteTask of(@NotNull RouteTask task) {
    return told(task, shipsOf(task.request(), task.ships()));
  }

  /**
   * Hides the concealed drives in the request of a job that answers with the stored plan. Its ships
   * may be others than those of the request, and their reader gets them without what they may not
   * see.
   *
   * @param task the job's task with the ships of the stored plan
   * @return the task to start
   */
  @NotNull
  RouteTask ofStored(@NotNull RouteTask task) {
    return told(task, task.ships());
  }

  @NotNull
  private RouteTask told(@NotNull RouteTask task, @NotNull List<RouteJobShip> ships) {
    return new RouteTask(
            kind,
            task.stops(),
            task.fingerprint(),
            task.currentUntil(),
            concealed.without(task.request()),
            ships,
            task.vanished(),
            task.work())
        .withBasedOn(task.basedOn());
  }

  /**
   * Leaves concealed loadouts and their drives out of what a route counts with. A drive chosen for
   * the route is part of the plan and stays.
   *
   * @param request the request the ships belong to
   * @param ships the ships
   * @return the ships to show
   */
  @NotNull
  @Unmodifiable
  List<RouteJobShip> shipsOf(@NotNull RouteRequest request, @NotNull List<RouteJobShip> ships) {
    return concealed.without(request, ships);
  }
}
