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

import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import java.util.Collection;
import java.util.List;
import java.util.Map;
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
   * Reads a mission for a caller who may see and manage it.
   *
   * @param missionId the mission
   * @return the mission with what the caller may do
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the mission is
   *     unknown
   * @throws org.springframework.security.access.AccessDeniedException when the caller may not see
   *     or not manage it
   */
  @NotNull
  RouteMission manageable(@NotNull UUID missionId);

  /**
   * Reads a mission for a caller who may see and manage it. It joins the caller's transaction and
   * holds the mission's row until that ends, so that the mission is not finished or opened again
   * meanwhile.
   *
   * @param missionId the mission
   * @return the mission with what the caller may do
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the mission is
   *     unknown
   * @throws org.springframework.security.access.AccessDeniedException when the caller may not see
   *     or not manage it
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
   * @throws org.springframework.security.access.AccessDeniedException when the caller may not see
   *     or not manage the mission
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
   * Tells which units of the mission a member flies and whether they lead it. It asks for the
   * member's id alone, so that work outside a request can ask as well; a right that comes from a
   * role does not count. The answer is as new as the last commit, whatever the caller's transaction
   * read before.
   *
   * @param missionId the mission
   * @param memberId the member
   * @return the member's part
   */
  @NotNull
  MissionPart partOf(@NotNull UUID missionId, @NotNull UUID memberId);

  /**
   * Names a mission for its audit log, asked without a request as well.
   *
   * @param missionId the mission
   * @return its name
   */
  @NotNull
  String nameOf(@NotNull UUID missionId);

  /**
   * Names members as a peer sees them (REQ-SEC-040).
   *
   * @param members the members
   * @return the ones that still have an account
   */
  @NotNull
  @Unmodifiable
  Map<UUID, UserReferenceDto> peers(@NotNull Collection<UUID> members);
}
