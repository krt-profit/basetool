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

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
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
   * Locks the mark of a ship, set or not.
   *
   * @param shipId the ship
   * @return the mark, locked for this transaction, if the ship ever had one
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT a FROM ActiveLoadout a WHERE a.id = :shipId")
  Optional<ActiveLoadout> lockOf(@Param("shipId") UUID shipId);

  /**
   * Locks the marks of some ships, set or not, in ascending id order and without loading them.
   *
   * @param shipIds the ships; never empty
   * @return the ships that ever had a mark
   */
  @Query(
      value =
          """
          SELECT ship_id FROM ship_active_loadout
          WHERE ship_id IN (:shipIds) ORDER BY ship_id FOR UPDATE
          """,
      nativeQuery = true)
  List<UUID> holdAllOf(@Param("shipIds") Collection<UUID> shipIds);

  /**
   * Locks the set marks of some ships, in ascending id order.
   *
   * @param shipIds the ships
   * @return the marks, locked for this transaction
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "SELECT a FROM ActiveLoadout a WHERE a.id IN :shipIds AND a.loadoutId IS NOT NULL"
          + " ORDER BY a.id")
  List<ActiveLoadout> lockMarkedOf(@Param("shipIds") Collection<UUID> shipIds);

  /**
   * Finds the ships of a member that have an active loadout.
   *
   * @param shipIds the ships to look at
   * @param ownerId the member
   * @return the marked ones the member owns
   */
  @Query(
      "SELECT a.id FROM ActiveLoadout a JOIN Ship o ON o.id = a.id WHERE a.id IN :shipIds"
          + " AND o.owner.id = :ownerId AND a.loadoutId IS NOT NULL")
  List<UUID> findMarkedOfOwner(
      @Param("shipIds") Collection<UUID> shipIds, @Param("ownerId") UUID ownerId);

  /**
   * Lists the ships whose mark was set before a patch's live time.
   *
   * @param cutoff the patch's live time
   * @return the ships and their owners
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.MarkedShip("
          + "a.id, o.owner.id) FROM ActiveLoadout a JOIN Ship o ON o.id = a.id WHERE"
          + MARKED_BEFORE)
  List<MarkedShip> findMarkedBefore(@Param("cutoff") Instant cutoff);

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
