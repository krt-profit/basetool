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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteOverviewReader.RouteOfMission;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The stored mission routes. */
interface MissionRouteRepository extends JpaRepository<MissionRoute, UUID> {

  /**
   * Lists a mission's routes in the mission's order.
   *
   * @param missionId the mission
   * @return the routes
   */
  List<MissionRoute> findByMissionIdOrderByOrderIndexAscIdAsc(UUID missionId);

  /**
   * Finds one route of a mission.
   *
   * @param id the route
   * @param missionId the mission
   * @return the route, or nothing when the mission has no such route
   */
  Optional<MissionRoute> findByIdAndMissionId(UUID id, UUID missionId);

  /**
   * Finds one route of a mission and locks it until the transaction ends.
   *
   * @param id the route
   * @param missionId the mission
   * @return the route, or nothing when the mission has no such route
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT r FROM MissionRoute r WHERE r.id = :id AND r.missionId = :missionId")
  Optional<MissionRoute> lock(@Param("id") UUID id, @Param("missionId") UUID missionId);

  /**
   * Finds a route and locks it until the transaction ends.
   *
   * @param id the route
   * @return the route, or nothing when it is gone
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT r FROM MissionRoute r WHERE r.id = :id")
  Optional<MissionRoute> lock(@Param("id") UUID id);

  /**
   * Reads the fleets of all routes, without their plans.
   *
   * @return one entry for each route
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.StoredFleet(
        r.id, r.fleet)
      FROM MissionRoute r
      """)
  List<StoredFleet> findFleets();

  /**
   * Replaces the fleet of a route the caller has locked and moves none of its counters.
   *
   * @param id the route
   * @param fleet the members
   * @return one, or none when the route is gone
   */
  @Modifying
  @Query("UPDATE MissionRoute r SET r.fleet = :fleet WHERE r.id = :id")
  int replaceFleet(@Param("id") UUID id, @Param("fleet") List<FleetMember> fleet);

  /**
   * Tells which mission a route belongs to.
   *
   * @param id the route
   * @return the mission, or nothing without such a route
   */
  @Query("SELECT r.missionId FROM MissionRoute r WHERE r.id = :id")
  Optional<UUID> findMissionId(@Param("id") UUID id);

  /**
   * Reads what a route is called.
   *
   * @param id the route
   * @return its name, or nothing without such a route
   */
  @Query("SELECT r.name FROM MissionRoute r WHERE r.id = :id")
  Optional<String> findName(@Param("id") UUID id);

  /**
   * Lists a mission's routes and locks them until the transaction ends, one after the other by
   * their ids.
   *
   * @param missionId the mission
   * @return the routes by id
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT r FROM MissionRoute r WHERE r.missionId = :missionId ORDER BY r.id")
  List<MissionRoute> lockAll(@Param("missionId") UUID missionId);

  /**
   * Lists the ids of a mission's routes.
   *
   * @param missionId the mission
   * @return the ids
   */
  @Query("SELECT r.id FROM MissionRoute r WHERE r.missionId = :missionId")
  List<UUID> findIdsByMissionId(@Param("missionId") UUID missionId);

  /**
   * Reads the figures of several missions' routes without their plans.
   *
   * @param missionIds the missions
   * @return the figures in each mission's order
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteOverviewReader$RouteOfMission(
          r.missionId,
          new de.greluc.krt.profit.basetool.backend.traderoute.api.MissionRouteOverview(
              r.id, r.name, r.content.title, r.content.shipCount, r.content.profit,
              r.content.seconds, r.content.profitPerHour, r.content.cautiousProfit,
              r.content.cautiousProfitPerHour))
      FROM MissionRoute r
      WHERE r.missionId IN :missionIds
      ORDER BY r.missionId, r.orderIndex, r.id
      """)
  List<RouteOfMission> findOverviews(@Param("missionIds") Collection<UUID> missionIds);
}
