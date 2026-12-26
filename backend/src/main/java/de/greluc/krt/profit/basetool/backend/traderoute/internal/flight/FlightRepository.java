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
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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
