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

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The stored saved routes. */
interface SavedRouteRepository extends JpaRepository<SavedRoute, UUID> {

  /** The advisory-lock space of the limit per member. */
  int LIMIT_LOCK_SPACE = 0x54525356;

  /** One list line per saved route aliased {@code s}. */
  String SUMMARY =
      """
      SELECT new de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteSummary(
        s.id, s.name, s.note, s.content.title, s.content.stopCount, s.content.shipCount,
        s.content.profit, s.content.seconds, s.content.profitPerHour, s.content.cautiousProfit,
        s.content.cautiousProfitPerHour, s.labelVersion, s.contentVersion, s.createdAt,
        s.lastOpenedAt, s.lastOpen, s.snapshotAt)
      FROM SavedRoute s
      """;

  /**
   * Lists a member's saved routes without their contents.
   *
   * @param userId the member
   * @return the lines, last opened first
   */
  @Query(SUMMARY + " WHERE s.userId = :userId ORDER BY s.lastOpenedAt DESC, s.id")
  List<SavedRouteSummary> findSummaries(@Param("userId") UUID userId);

  /**
   * Lists a member's saved routes with their contents.
   *
   * @param userId the member
   * @return the routes, last opened first
   */
  List<SavedRoute> findByUserIdOrderByLastOpenedAtDescIdAsc(UUID userId);

  /**
   * Finds a saved route of a member.
   *
   * @param id the saved route
   * @param userId the member
   * @return the saved route, or nothing when the member has none with that id
   */
  Optional<SavedRoute> findByIdAndUserId(UUID id, UUID userId);

  /**
   * Finds a saved route of a member and locks it until the transaction ends.
   *
   * @param id the saved route
   * @param userId the member
   * @return the saved route, or nothing when the member has none with that id
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM SavedRoute s WHERE s.id = :id AND s.userId = :userId")
  Optional<SavedRoute> lockOwn(@Param("id") UUID id, @Param("userId") UUID userId);

  /**
   * Names the owners of some saved routes.
   *
   * @param ids the saved routes
   * @return each route with its member
   */
  @Query(
      """
      SELECT s.id, s.userId FROM SavedRoute s WHERE s.id IN :ids
      """)
  List<RouteOwner> findOwners(@Param("ids") Collection<UUID> ids);

  /**
   * Locks the routes some members hold until the transaction ends, by their ids. Loads no route.
   *
   * @param memberIds the members
   * @return the locked routes' ids
   */
  @NativeQuery(
      "SELECT id FROM trade_route_saved WHERE user_id IN (:memberIds) ORDER BY id FOR UPDATE")
  List<UUID> lockAllOf(@Param("memberIds") Collection<UUID> memberIds);

  /**
   * Counts a member's saved routes.
   *
   * @param userId the member
   * @return how many there are
   */
  long countByUserId(UUID userId);

  /**
   * Lets two saves of one member count and insert one after the other. The transaction holds the
   * lock until it ends.
   *
   * @param userId the member
   * @return always one
   */
  @NativeQuery(
      "SELECT 1 FROM pg_advisory_xact_lock("
          + LIMIT_LOCK_SPACE
          + ", hashtext(CAST(:userId AS text)))")
  int lockLimit(@Param("userId") UUID userId);

  /**
   * A saved route and its member.
   *
   * @param routeId the saved route
   * @param ownerId the member's {@code app_user.id}
   */
  record RouteOwner(UUID routeId, UUID ownerId) {}
}
