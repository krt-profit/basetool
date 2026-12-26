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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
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

/** Spring Data repository for Mission Unit. */
public interface MissionUnitRepository extends JpaRepository<MissionUnit, UUID> {
  /**
   * Finds the mission units that carry one of the given ships.
   *
   * @param shipIds the ships
   * @return the units, ordered by id
   */
  List<MissionUnit> findByShipIdInOrderById(Collection<UUID> shipIds);

  /**
   * Locks the mission units that carry one of the given ships, by their ids, until the transaction
   * ends. Rows that only refer to a unit can still be written.
   *
   * @param shipIds the ships, at least one
   * @return the locked units' ids
   */
  @NativeQuery(
      "SELECT id FROM mission_unit WHERE ship_id IN (:shipIds) ORDER BY id FOR NO KEY UPDATE")
  List<UUID> lockIdsCarrying(@Param("shipIds") Collection<UUID> shipIds);

  /**
   * Counts the given ships at least one mission unit carries, for the loaner dry run
   * (REQ-HANGAR-037).
   *
   * @param shipIds the ships asked about, not empty
   * @return how many of them a unit carries
   */
  @Query("SELECT COUNT(DISTINCT u.ship.id) FROM MissionUnit u WHERE u.ship.id IN :shipIds")
  long countDistinctShipsIn(@Param("shipIds") Collection<UUID> shipIds);

  /**
   * Locks a unit against another ship and reads the ship it carries. The managed unit keeps the
   * state it was loaded with.
   *
   * @param unitId the unit
   * @return the committed ship of the unit; empty without a ship or a unit
   */
  @Query(
      value = "SELECT ship_id FROM mission_unit WHERE id = :unitId FOR NO KEY UPDATE",
      nativeQuery = true)
  Optional<UUID> lockShipOf(@Param("unitId") UUID unitId);

  /**
   * Locks every mission unit planned with a ship type in ascending id order, so a ship-type merge
   * can move them onto the ship type that stays (REQ-DATA-042).
   *
   * @param shipTypeId the ship type being merged away
   * @return its units, locked for this transaction, ordered by id
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT u FROM MissionUnit u WHERE u.shipType.id = :shipTypeId ORDER BY u.id")
  List<MissionUnit> lockAllByShipTypeId(@Param("shipTypeId") UUID shipTypeId);

  /**
   * Reads every mission unit that carries a ship of the given owner, as a projection that loads no
   * unit, mission, ship or member into the persistence context.
   *
   * @param ownerId the ships' owner
   * @return one release per unit, ordered by mission and unit; empty when no unit carries one
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.mission.internal.UnitShipRelease(
        u.id, u.name, m.id, m.name, m.status, r.id, s.id, st.name)
      FROM MissionUnit u
      JOIN u.mission m
      JOIN u.ship s
      JOIN s.shipType st
      LEFT JOIN u.responsibleUser r
      WHERE s.owner.id = :ownerId
      ORDER BY m.id, u.id
      """)
  List<UnitShipRelease> findShipReleasesByShipOwnerId(@Param("ownerId") UUID ownerId);

  /**
   * Clears the ship on every mission unit that carries a ship of the given owner in one statement,
   * bumping each touched row's {@code version} so an open edit form holding the old one is refused.
   *
   * <p>Keeps the persistence context: clearing it would detach the member the account deletion is
   * about to remove.
   *
   * @param ownerId the ships' owner
   * @param now the instant written to each released unit's {@code updatedAt}
   * @return the number of units released
   */
  @Modifying
  @Query(
      """
      UPDATE MissionUnit u SET u.ship = NULL, u.version = u.version + 1, u.updatedAt = :now
      WHERE u.ship.id IN (SELECT s.id FROM Ship s WHERE s.owner.id = :ownerId)
      """)
  int releaseShipsOfOwner(@Param("ownerId") UUID ownerId, @Param("now") Instant now);
}
