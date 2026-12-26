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
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the mission module tells and grants the module that keeps a mission's trade routes. The
 * access to the routes is the access to the mission (REQ-TRADE-097).
 */
public interface MissionRouteBoard {

  /**
   * Reads a mission for a caller who may see it.
   *
   * @param missionId the mission
   * @return the mission with what the caller may do
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the mission is
   *     unknown
   * @throws org.springframework.security.access.AccessDeniedException when the caller may not see
   *     it
   */
  @NotNull
  RouteMission readable(@NotNull UUID missionId);

  /**
   * Reads a mission for a caller who may manage it.
   *
   * @param missionId the mission
   * @return the mission with what the caller may do
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the mission is
   *     unknown
   * @throws org.springframework.security.access.AccessDeniedException when the caller may not
   *     manage it
   */
  @NotNull
  RouteMission manageable(@NotNull UUID missionId);

  /**
   * Reads a mission for a caller who may manage it. It joins the caller's transaction and holds the
   * mission's row until that ends, so that the mission is not finished or opened again meanwhile.
   *
   * @param missionId the mission
   * @return the mission with what the caller may do
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the mission is
   *     unknown
   * @throws org.springframework.security.access.AccessDeniedException when the caller may not
   *     manage it
   */
  @NotNull
  RouteMission holdManageable(@NotNull UUID missionId);

  /**
   * Checks and moves the counter of the mission's route order. It joins the caller's transaction
   * and holds the mission's row until that ends, so that two changes of the order never mix and the
   * mission is not finished or opened again meanwhile.
   *
   * @param missionId the mission
   * @param expectedVersion the counter the caller last saw
   * @return the mission with the new counter
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   * @throws org.springframework.security.access.AccessDeniedException when the caller may not
   *     manage the mission
   */
  @NotNull
  RouteMission changeOrder(@NotNull UUID missionId, long expectedVersion);

  /**
   * Lists the mission's units with the ship each of them flies.
   *
   * @param missionId a mission the caller may see
   * @return the units by name
   */
  @NotNull
  @Unmodifiable
  List<RouteUnit> units(@NotNull UUID missionId);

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
