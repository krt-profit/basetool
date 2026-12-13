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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The concept marks committed P4K APPLYs left for their settlement (REQ-P4K-081). */
interface P4kPendingConceptMarkRepository extends Repository<P4kPendingConceptMark, UUID> {

  /**
   * Notes a moved mark; a mark already pending keeps its earlier state and run, so the settlement
   * compares against the state before the earliest unsettled APPLY.
   *
   * @param shipTypeId the ship type
   * @param heldP4kGuid whether it held a P4K GUID before the APPLY
   * @param heldPledgeMark whether the pledge dataset listed it before the APPLY
   * @param runId the APPLY's run
   * @param notedAt the APPLY's time
   * @return {@code 1} when noted, {@code 0} when one was pending already
   */
  @Modifying
  @Query(
      value =
          "INSERT INTO p4k_concept_mark_pending"
              + " (ship_type_id, held_p4k_guid, held_pledge_mark, run_id, noted_at)"
              + " VALUES (:shipTypeId, :heldP4kGuid, :heldPledgeMark, :runId, :notedAt)"
              + " ON CONFLICT (ship_type_id) DO NOTHING",
      nativeQuery = true)
  int note(
      @Param("shipTypeId") UUID shipTypeId,
      @Param("heldP4kGuid") boolean heldP4kGuid,
      @Param("heldPledgeMark") boolean heldPledgeMark,
      @Param("runId") UUID runId,
      @Param("notedAt") Instant notedAt);

  /**
   * Tells whether a mark another APPLY noted is pending.
   *
   * @param runId the APPLY whose own marks do not count
   * @return {@code true} while a mark of another run waits for its settlement
   */
  @Query("SELECT COUNT(m) > 0 FROM P4kPendingConceptMark m WHERE m.runId <> :runId")
  boolean anyNotedByOtherRun(@Param("runId") UUID runId);

  /**
   * Tells whether any mark is pending.
   *
   * @return {@code true} while at least one mark waits for its settlement
   */
  @Query("SELECT COUNT(m) > 0 FROM P4kPendingConceptMark m")
  boolean anyPending();

  /**
   * Lists every pending mark, the newest first.
   *
   * @return the marks
   */
  @Query("SELECT m FROM P4kPendingConceptMark m ORDER BY m.notedAt DESC, m.shipTypeId")
  List<P4kPendingConceptMark> findAllNewestFirst();

  /**
   * Removes settled marks.
   *
   * @param shipTypeIds the settled marks' ship types
   * @return how many were removed
   */
  @Modifying
  @Query("DELETE FROM P4kPendingConceptMark m WHERE m.shipTypeId IN :shipTypeIds")
  int deleteSettled(@Param("shipTypeIds") Collection<UUID> shipTypeIds);
}
