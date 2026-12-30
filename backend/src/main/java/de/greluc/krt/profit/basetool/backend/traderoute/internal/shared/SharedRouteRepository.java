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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.shared;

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

/** The stored shared routes. */
interface SharedRouteRepository extends JpaRepository<SharedRoute, UUID> {

  /**
   * Lists what a member shares without the contents.
   *
   * @param userId the member
   * @return the lines, the newest share first
   */
  @Query(
      """
      SELECT s.id AS id, s.name AS name, s.content.title AS title,
        s.content.stopCount AS stops, s.content.shipCount AS ships, s.content.profit AS profit,
        s.content.seconds AS seconds, s.content.profitPerHour AS profitPerHour,
        s.content.cautiousProfit AS cautiousProfit,
        s.content.cautiousProfitPerHour AS cautiousProfitPerHour, s.createdAt AS sharedAt
      FROM SharedRoute s WHERE s.userId = :userId ORDER BY s.createdAt DESC, s.id
      """)
  List<SharedRouteLine> findLines(@Param("userId") UUID userId);

  /**
   * Finds a shared route of a member and locks it until the transaction ends.
   *
   * @param id the shared route
   * @param userId the member
   * @return the shared route, or nothing when the member shares none with that id
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM SharedRoute s WHERE s.id = :id AND s.userId = :userId")
  Optional<SharedRoute> lockOwn(@Param("id") UUID id, @Param("userId") UUID userId);

  /**
   * Finds everything a member shares and locks it until the transaction ends.
   *
   * @param userId the member
   * @return the shared routes
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM SharedRoute s WHERE s.userId = :userId ORDER BY s.id")
  List<SharedRoute> lockAllOwn(@Param("userId") UUID userId);

  /**
   * Locks the routes some members hold until the transaction ends, by their ids. Loads no route.
   *
   * @param memberIds the members
   * @return the locked routes' ids
   */
  @NativeQuery(
      "SELECT id FROM trade_route_shared WHERE user_id IN (:memberIds) ORDER BY id FOR UPDATE")
  List<UUID> lockAllOf(@Param("memberIds") Collection<UUID> memberIds);

  /**
   * Counts what a member shares.
   *
   * @param userId the member
   * @return how many shared routes there are
   */
  long countByUserId(UUID userId);
}
