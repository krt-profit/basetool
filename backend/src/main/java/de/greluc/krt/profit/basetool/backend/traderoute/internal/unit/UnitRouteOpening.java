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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.unit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEcho;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteReopening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/** Opens unit routes for whoever reads them and stores nothing (REQ-TRADE-096). */
@Service
@RequiredArgsConstructor
public class UnitRouteOpening {

  private final UnitRouteService routes;
  private final RouteReopening reopening;

  /**
   * Computes a unit route anew on its stops with the reader's own stop times.
   *
   * @param reader the member who opens it and the channel the job is started through
   * @param routeId the unit route
   * @return the unit route and the job
   * @throws TradeRouteProblemException when the reader's budget is used up or the fast lane has no
   *     room
   */
  @NotNull
  public UnitRouteOpened open(@NotNull JobOwner reader, @NotNull UUID routeId) {
    UnitRouteService.Read read = routes.read(reader.memberId(), routeId);
    return new UnitRouteOpened(
        read.summary(), reopening.reopen(read.stored(), reader, RouteEcho.FULL).job());
  }
}
