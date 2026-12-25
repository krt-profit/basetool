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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code MissionRouteCreateRequest}: pulls a copy of a route into a
 * mission (REQ-TRADE-097).
 *
 * @param routesVersion the version of the order the page last saw
 * @param source the job and the route in it, or {@code null} for another source
 * @param savedRouteId a saved route of the member, or {@code null}
 * @param unitRouteId a unit route the member reads, or {@code null}
 * @param shareCode the code of a shared route, or {@code null}
 * @param fleet the mission units of a computed route, or {@code null}
 * @param name what the mission calls it
 * @param note the note every reader of the mission sees
 */
@DtoMirror
public record MissionRouteCreateRequest(
    Long routesVersion,
    RouteBase source,
    UUID savedRouteId,
    UUID unitRouteId,
    String shareCode,
    List<UUID> fleet,
    String name,
    String note) {

  /**
   * Leaves the share code and the free texts out.
   *
   * @return the version only
   */
  @Override
  public String toString() {
    return "MissionRouteCreateRequest[routesVersion=" + routesVersion + "]";
  }
}
