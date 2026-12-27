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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A member's saved routes for the other channels of the application (REQ-TRADE-080 to
 * REQ-TRADE-083), with the web's limit, counters, audit and live update. A route of another member
 * answers like one that does not exist.
 */
public interface MemberSavedRoutes {

  /**
   * Lists the routes.
   *
   * @param memberId the member
   * @return the routes, last opened first
   */
  @NotNull
  @Unmodifiable
  List<SavedRouteView> list(@NotNull UUID memberId);

  /**
   * Reads a route.
   *
   * @param memberId the member
   * @param routeId the route
   * @return the route
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the member has none
   *     with that id
   */
  @NotNull
  SavedRouteView read(@NotNull UUID memberId, @NotNull UUID routeId);

  /**
   * Reads a route and keeps every other write away until the caller's transaction ends.
   *
   * @param memberId the member
   * @param routeId the route
   * @return the route
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the member has none
   *     with that id
   */
  @NotNull
  SavedRouteView lock(@NotNull UUID memberId, @NotNull UUID routeId);

  /**
   * Saves a route a job of the channel found.
   *
   * @param memberId the member
   * @param channel the channel the job was started through
   * @param source the job's route
   * @param name the name
   * @param note the note, or {@code null}
   * @return the saved route
   * @throws TradeRouteProblemException when the member has no such job route, or keeps too many
   *     routes already
   */
  @NotNull
  SavedRouteVersions save(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull @Valid RouteBase source,
      @NotNull String name,
      @Nullable String note);

  /**
   * Replaces the name and the note.
   *
   * @param memberId the member
   * @param routeId the route
   * @param name the new name
   * @param note the new note, or {@code null} for none
   * @param labelVersion the counter the change is based on
   * @return the route after the change
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @NotNull
  SavedRouteVersions changeLabel(
      @NotNull UUID memberId,
      @NotNull UUID routeId,
      @NotNull String name,
      @Nullable String note,
      long labelVersion);

  /**
   * Replaces request, stops and snapshot by those of a route a job of the channel found.
   *
   * @param memberId the member
   * @param channel the channel the job was started through
   * @param routeId the route
   * @param source the job's route
   * @param contentVersion the counter the change is based on
   * @return the route after the change
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @NotNull
  SavedRouteVersions replaceContent(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID routeId,
      @NotNull @Valid RouteBase source,
      long contentVersion);

  /**
   * Deletes a route for good.
   *
   * @param memberId the member
   * @param routeId the route
   * @param contentVersion the counter of the content the caller last saw
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  void delete(@NotNull UUID memberId, @NotNull UUID routeId, long contentVersion);
}
