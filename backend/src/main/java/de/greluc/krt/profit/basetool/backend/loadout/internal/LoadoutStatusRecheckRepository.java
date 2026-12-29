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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The catalogue changes whose loadouts wait to be compared once more (REQ-LXCH-003). */
public interface LoadoutStatusRecheckRepository extends Repository<LoadoutStatusRecheck, UUID> {

  /**
   * Notes a change.
   *
   * @param id the recheck's id
   * @param judged the {@link LoadoutsJudged} as JSON
   * @param notedAt the time
   * @return always one
   */
  @Modifying
  @Query(
      value =
          "INSERT INTO loadout_status_recheck (id, judged, noted_at)"
              + " VALUES (:id, :judged, :notedAt)",
      nativeQuery = true)
  int note(@Param("id") UUID id, @Param("judged") String judged, @Param("notedAt") Instant notedAt);

  /**
   * Locks a recheck for this transaction.
   *
   * @param id the recheck
   * @return what was judged, or empty when it is done or another transaction is at it
   */
  @Query(
      value = "SELECT judged FROM loadout_status_recheck WHERE id = :id FOR UPDATE SKIP LOCKED",
      nativeQuery = true)
  Optional<String> claim(@Param("id") UUID id);

  /**
   * Removes a recheck this transaction claimed.
   *
   * @param id the recheck
   * @return always one
   */
  @Modifying
  @Query(value = "DELETE FROM loadout_status_recheck WHERE id = :id", nativeQuery = true)
  int remove(@Param("id") UUID id);

  /**
   * Lists the waiting rechecks.
   *
   * @return their ids, the oldest first
   */
  @Query("SELECT r.id FROM LoadoutStatusRecheck r ORDER BY r.notedAt, r.id")
  List<UUID> findWaiting();

  /**
   * Reads when the oldest waiting recheck was noted.
   *
   * @return the time, or empty when none waits
   */
  @Query("SELECT MIN(r.notedAt) FROM LoadoutStatusRecheck r")
  Optional<Instant> findOldestNotedAt();
}
