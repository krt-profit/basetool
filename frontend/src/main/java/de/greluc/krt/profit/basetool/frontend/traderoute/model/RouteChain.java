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
 * Frontend mirror of the backend {@code RouteChain}: the routes one unit flies in turn
 * (REQ-TRADE-103).
 *
 * @param unitId the unit
 * @param links its routes
 * @param transfers the empty flight from each route to the next
 * @param seconds how long all of it takes, or {@code null} when unknown
 */
@DtoMirror
public record RouteChain(UUID unitId, List<Link> links, List<Transfer> transfers, Double seconds) {

  /**
   * A route of the chain.
   *
   * @param routeId the mission route
   * @param ship the position of the unit's ship in the plan
   */
  @DtoMirror
  public record Link(UUID routeId, int ship) {}

  /**
   * The empty flight between two routes.
   *
   * @param fromTerminalName where the earlier route ends
   * @param toTerminalName where the later route starts
   * @param seconds how long it takes, or {@code null} when unknown
   * @param metres how far it is, or {@code null} when unknown
   */
  @DtoMirror
  public record Transfer(
      String fromTerminalName, String toTerminalName, Double seconds, Double metres) {}
}
