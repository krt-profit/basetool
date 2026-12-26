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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The members' flight histories. */
interface EndedFlightRepository extends JpaRepository<EndedFlight, UUID> {

  /**
   * Lists a member's ended flights without their routes.
   *
   * @param userId the member
   * @return the entries, the last ended first
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine(
        e.id, e.title, e.sourceKind, e.outcome, e.stopReached, e.stopCount, e.shipCount,
        e.earnedProfit, e.plannedProfit, e.endedAt)
      FROM EndedFlight e WHERE e.userId = :userId ORDER BY e.endedAt DESC, e.id
      """)
  List<FlightHistoryLine> findLines(@Param("userId") UUID userId);

  /**
   * Finds a member's ended flights with their routes.
   *
   * @param userId the member
   * @return the entries, the last ended first
   */
  List<EndedFlight> findByUserIdOrderByEndedAtDescId(UUID userId);

  /**
   * Finds an ended flight of a member.
   *
   * @param id the entry
   * @param userId the member
   * @return the entry, or nothing when the member has none with that id
   */
  Optional<EndedFlight> findByIdAndUserId(UUID id, UUID userId);

  /**
   * Lists the ended flights of a mission route, the latest first.
   *
   * @param missionRouteId the mission route
   * @return the entries without their routes
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine(
        e.id, e.title, e.sourceKind, e.outcome, e.stopReached, e.stopCount, e.shipCount,
        e.earnedProfit, e.plannedProfit, e.endedAt)
      FROM EndedFlight e WHERE e.missionRouteId = :missionRouteId ORDER BY e.endedAt DESC, e.id
      """)
  List<FlightHistoryLine> findMissionLines(@Param("missionRouteId") UUID missionRouteId);

  /**
   * Finds an ended flight of a mission route.
   *
   * @param id the entry
   * @param missionRouteId the mission route
   * @return the entry, or nothing when the route has none with that id
   */
  Optional<EndedFlight> findByIdAndMissionRouteId(UUID id, UUID missionRouteId);

  /**
   * Deletes a member's oldest entries beyond a number.
   *
   * @param userId the member
   * @param kept how many stay
   * @return how many were deleted
   */
  @Modifying
  @NativeQuery(
      """
      DELETE FROM trade_route_flight_history WHERE id IN (
        SELECT h.id FROM trade_route_flight_history h WHERE h.user_id = :userId
        ORDER BY h.ended_at DESC, h.id OFFSET :kept)
      """)
  int deleteBeyond(@Param("userId") UUID userId, @Param("kept") int kept);

  /**
   * Deletes the entries of every member that ended before a time; those of missions stay.
   *
   * @param before the time
   * @return how many were deleted
   */
  @Modifying
  @Query("DELETE FROM EndedFlight e WHERE e.userId IS NOT NULL AND e.endedAt < :before")
  int deleteEndedBefore(@Param("before") Instant before);
}
