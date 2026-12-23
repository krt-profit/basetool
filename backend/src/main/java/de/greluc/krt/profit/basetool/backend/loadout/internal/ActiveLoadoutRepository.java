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

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutResetCount;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for the active marks of hangar ships (REQ-LOADOUT-002). */
@Repository
public interface ActiveLoadoutRepository extends JpaRepository<ActiveLoadout, UUID> {

  /** The mark aliased {@code a} is set and older than the cutoff (REQ-LOADOUT-023). */
  String MARKED_BEFORE = " a.loadoutId IS NOT NULL AND a.markedAt < :cutoff ";

  /**
   * Counts the ships with an active loadout.
   *
   * @return the number of ships
   */
  long countByLoadoutIdNotNull();

  /**
   * Counts the marks set before a patch's live time and the members who own their ships.
   *
   * @param cutoff the patch's live time
   * @param inGameShipsWiped whether the ships the patch wipe removes are left out
   * @return the ships and their distinct owners
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutResetCount("
          + "COUNT(a), COUNT(DISTINCT o.owner.id)) FROM ActiveLoadout a JOIN Ship o ON o.id = a.id"
          + " WHERE"
          + MARKED_BEFORE
          + "AND (:inGameShipsWiped = false OR NOT EXISTS (SELECT s FROM Ship s WHERE s.id = a.id"
          + " AND "
          + ShipRepository.PATCH_WIPEABLE
          + "))")
  LoadoutResetCount countMarkedBefore(
      @Param("cutoff") Instant cutoff, @Param("inGameShipsWiped") boolean inGameShipsWiped);

  /**
   * Counts the marks set before a patch's live time per member who owns their ships.
   *
   * @param cutoff the patch's live time
   * @return one count per affected member
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.MemberMarkCount("
          + "o.owner.id, COUNT(a)) FROM ActiveLoadout a JOIN Ship o ON o.id = a.id WHERE"
          + MARKED_BEFORE
          + "GROUP BY o.owner.id")
  List<MemberMarkCount> countMarkedBeforeByMember(@Param("cutoff") Instant cutoff);

  /**
   * Locks the marks set before a patch's live time, in ascending id order.
   *
   * @param cutoff the patch's live time
   * @return the marks, locked for this transaction
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT a FROM ActiveLoadout a WHERE" + MARKED_BEFORE + "ORDER BY a.id")
  List<ActiveLoadout> lockMarkedBefore(@Param("cutoff") Instant cutoff);
}
