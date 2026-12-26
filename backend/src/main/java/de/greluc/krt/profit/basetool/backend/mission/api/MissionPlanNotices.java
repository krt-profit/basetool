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

package de.greluc.krt.profit.basetool.backend.mission.api;

import java.util.Collection;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Tells a mission's participants about the plans of its routes. */
public interface MissionPlanNotices {

  /**
   * Tells the registered participants of a route fleet's units, the owners of their hangar ships
   * and their crews, that the route's stored plan changed (REQ-TRADE-176). It joins the caller's
   * transaction and sends after the commit.
   *
   * @param missionId the mission
   * @param routeId the route
   * @param position the route's place in the mission's order, counted from 1
   * @param unitIds the units of the fleet
   */
  void planChanged(
      @NotNull UUID missionId,
      @NotNull UUID routeId,
      int position,
      @NotNull Collection<UUID> unitIds);
}
