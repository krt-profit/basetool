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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Which client started which running share (REQ-LXCH-008). */
public interface ExchangeShareOriginRepository extends JpaRepository<ExchangeShareOrigin, UUID> {

  /**
   * Lists the running shares a client started since a point in time.
   *
   * @param userId the member
   * @param clientId the client
   * @param from the start of the span
   * @return the shares
   */
  List<ExchangeShareOrigin> findByUserIdAndClientIdAndCreatedAtGreaterThanEqual(
      UUID userId, String clientId, Instant from);

  /**
   * Lists every running share a client started.
   *
   * @param userId the member
   * @param clientId the client
   * @return the shares' ids
   */
  @Query(
      "SELECT o.shareId FROM ExchangeShareOrigin o"
          + " WHERE o.userId = :userId AND o.clientId = :clientId")
  Set<UUID> findShareIds(@Param("userId") UUID userId, @Param("clientId") String clientId);

  /**
   * Counts the running shares each client of a member started, with one query.
   *
   * @param userId the member
   * @return one row per client that started one
   */
  @Query(
      "SELECT o.clientId AS clientId, COUNT(o) AS shares FROM ExchangeShareOrigin o"
          + " WHERE o.userId = :userId GROUP BY o.clientId")
  List<ClientShares> countByClient(@Param("userId") UUID userId);

  /** How many running shares of a member one client started. */
  interface ClientShares {

    /**
     * Returns the client.
     *
     * @return the client id
     */
    String getClientId();

    /**
     * Returns how many of its shares run.
     *
     * @return the number
     */
    long getShares();
  }
}
