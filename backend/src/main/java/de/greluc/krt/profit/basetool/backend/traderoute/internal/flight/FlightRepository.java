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

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The running flights. */
interface FlightRepository extends JpaRepository<Flight, UUID> {

  /** The advisory-lock space of the one flight per member. */
  int START_LOCK_SPACE = 0x54525346;

  /**
   * Finds the route a member flies.
   *
   * @param userId the member
   * @return the flight, or nothing
   */
  Optional<Flight> findByUserId(UUID userId);

  /**
   * Finds the route a member flies and locks it until the transaction ends.
   *
   * @param userId the member
   * @return the flight, or nothing, also when it ended while the lock was waited for
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT f FROM Flight f WHERE f.userId = :userId")
  Optional<Flight> lockByUserId(@Param("userId") UUID userId);

  /**
   * Finds a flight of a member and locks it until the transaction ends.
   *
   * @param id the flight
   * @param userId the member
   * @return the flight, or nothing when the member flies none with that id
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT f FROM Flight f WHERE f.id = :id AND f.userId = :userId")
  Optional<Flight> lockOwn(@Param("id") UUID id, @Param("userId") UUID userId);

  /**
   * Finds a flight of a member or any mission flight and locks it until the transaction ends.
   *
   * @param id the flight
   * @param userId the member
   * @return the flight, or nothing for another member's
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      SELECT f FROM Flight f
      WHERE f.id = :id AND (f.userId = :userId OR f.missionRouteId IS NOT NULL)
      """)
  Optional<Flight> lockOwnOrMission(@Param("id") UUID id, @Param("userId") UUID userId);

  /**
   * Finds the flight of a mission route.
   *
   * @param missionRouteId the mission route
   * @return the flight, or nothing
   */
  Optional<Flight> findByMissionRouteId(UUID missionRouteId);

  /**
   * Finds the flights of mission routes and locks them, in the order of their ids, until the
   * transaction ends.
   *
   * @param missionRouteIds the mission routes
   * @return the flights, without one that ended while the lock was waited for
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT f FROM Flight f WHERE f.missionRouteId IN :missionRouteIds ORDER BY f.id")
  List<Flight> lockAllOfRoutes(@Param("missionRouteIds") Collection<UUID> missionRouteIds);

  /**
   * Reads who flies mission routes, without their flights.
   *
   * @param missionRouteIds the routes asked for
   * @return one entry for each route with a running flight
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownFleet(
        f.missionRouteId, f.fleet)
      FROM Flight f WHERE f.missionRouteId IN :missionRouteIds
      """)
  List<FlownFleet> findFlown(@Param("missionRouteIds") Collection<UUID> missionRouteIds);

  /**
   * Reads who flies, for every mission flight.
   *
   * @return one entry for each mission route with a running flight
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownFleet(
        f.missionRouteId, f.fleet)
      FROM Flight f WHERE f.missionRouteId IS NOT NULL
      """)
  List<FlownFleet> findAllFlown();

  /**
   * Replaces the units of a flight the caller has locked and moves none of its counters.
   *
   * @param id the flight
   * @param fleet the units
   * @return one, or none when the flight is gone
   */
  @Modifying
  @Query("UPDATE Flight f SET f.fleet = :fleet WHERE f.id = :id")
  int replaceFleet(@Param("id") UUID id, @Param("fleet") List<FlownUnit> fleet);

  /**
   * Finds the mission flights some members ticked a loading job of and locks them, in the order of
   * their ids, until the transaction ends.
   *
   * @param members the members
   * @return the flights
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      SELECT f FROM Flight f WHERE EXISTS (
        SELECT 1 FROM FlightLoading l WHERE l.flightId = f.id AND l.tickedBy IN :members)
      ORDER BY f.id
      """)
  List<Flight> lockTickedBy(@Param("members") Collection<UUID> members);

  /**
   * Finds a flight nobody wrote to for too long and locks it until the transaction ends.
   *
   * @param id the flight
   * @param before the oldest last write that keeps a flight running
   * @return the flight, or nothing when it ended or somebody wrote to it meanwhile
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT f FROM Flight f WHERE f.id = :id AND f.lastWriteAt < :before")
  Optional<Flight> lockExpired(@Param("id") UUID id, @Param("before") Instant before);

  /**
   * Lists the flights nobody wrote to for too long.
   *
   * @param before the oldest last write that keeps a flight running
   * @return their ids
   */
  @Query("SELECT f.id FROM Flight f WHERE f.lastWriteAt < :before ORDER BY f.lastWriteAt")
  List<UUID> findExpired(@Param("before") Instant before);

  /**
   * Counts a member's flights.
   *
   * @param userId the member
   * @return one or none
   */
  long countByUserId(UUID userId);

  /**
   * Lets two starts of one member follow each other. The transaction holds the lock until it ends.
   *
   * @param userId the member
   * @return always one
   */
  @NativeQuery(
      "SELECT 1 FROM pg_advisory_xact_lock("
          + START_LOCK_SPACE
          + ", hashtext(CAST(:userId AS text)))")
  int lockStart(@Param("userId") UUID userId);
}
