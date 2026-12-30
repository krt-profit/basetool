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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.unit;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The stored unit routes. */
interface UnitRouteRepository extends JpaRepository<UnitRoute, UUID> {

  /** The advisory-lock space of the limit per unit. */
  int LIMIT_LOCK_SPACE = 0x54525455;

  /** One list line per unit route aliased {@code r} of the unit aliased {@code o}. */
  String LINE =
      """
      SELECT new de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteLine(
        r.id, o, r.contributorId,
        COALESCE(NULLIF(TRIM(u.displayName), ''), u.username), r.name, r.note,
        r.content.title, r.content.stopCount, r.content.shipCount, r.content.profit,
        r.content.seconds, r.content.profitPerHour, r.content.cautiousProfit,
        r.content.cautiousProfitPerHour, r.labelVersion, r.contentVersion, r.snapshotAt)
      FROM UnitRoute r JOIN r.owningOrgUnit o LEFT JOIN User u ON u.id = r.contributorId
      """;

  /** Narrows the lines to a scope and orders them. */
  String IN_SCOPE =
      """
      WHERE (:isAdminAllScope = true
          OR (:scopeOrgUnitId IS NOT NULL AND o.id = :scopeOrgUnitId)
          OR (:scopeOrgUnitId IS NULL AND o.id IN :memberOrgUnitIds))
        AND (:unitId IS NULL OR o.id = :unitId)
      ORDER BY o.name, o.id, r.name, r.id
      """;

  /**
   * Lists the unit routes of a scope without their contents.
   *
   * @param isAdminAllScope whether every unit is in scope
   * @param scopeOrgUnitId the only unit in scope, or {@code null}
   * @param memberOrgUnitIds the units in scope without a single one
   * @param unitId the unit to narrow to, or {@code null} for every unit in scope
   * @return the lines by unit and name
   */
  @Query(LINE + IN_SCOPE)
  List<UnitRouteLine> findLines(
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("scopeOrgUnitId") @Nullable UUID scopeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds,
      @Param("unitId") @Nullable UUID unitId);

  /**
   * Lists one unit route without its content.
   *
   * @param id the unit route
   * @return the line, or nothing without such a route
   */
  @Query(LINE + " WHERE r.id = :id")
  Optional<UnitRouteLine> findLine(@Param("id") UUID id);

  /**
   * Finds a unit route and locks it until the transaction ends.
   *
   * @param id the unit route
   * @return the unit route, or nothing without one
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT r FROM UnitRoute r WHERE r.id = :id")
  Optional<UnitRoute> lock(@Param("id") UUID id);

  /**
   * Lists the units that keep a route.
   *
   * @return the units' ids, each once
   */
  @Query("SELECT DISTINCT r.owningOrgUnit.id FROM UnitRoute r")
  List<UUID> findOwningOrgUnitIds();

  /**
   * Counts the routes of each of some units.
   *
   * @param unitIds the units
   * @return a count per unit that keeps a route
   */
  @Query(
      """
      SELECT r.owningOrgUnit.id AS unitId, COUNT(r) AS routes FROM UnitRoute r
      WHERE r.owningOrgUnit.id IN :unitIds GROUP BY r.owningOrgUnit.id
      """)
  List<UnitCount> countPerUnit(@Param("unitIds") Collection<UUID> unitIds);

  /**
   * Counts a unit's routes.
   *
   * @param unitId the unit
   * @return how many there are
   */
  long countByOwningOrgUnitId(UUID unitId);

  /**
   * Locks the routes some members hold until the transaction ends, by their ids. Loads no route.
   *
   * @param memberIds the members
   * @return the locked routes' ids
   */
  @NativeQuery(
      "SELECT id FROM trade_route_unit WHERE contributor_id IN (:memberIds) ORDER BY id FOR UPDATE")
  List<UUID> lockAllOf(@Param("memberIds") Collection<UUID> memberIds);

  /**
   * Counts the routes a member added to any unit.
   *
   * @param contributorId the member
   * @return how many there are
   */
  long countByContributorId(UUID contributorId);

  /**
   * Lets two additions to one unit count and insert one after the other. The transaction holds the
   * lock until it ends.
   *
   * @param unitId the unit
   * @return always one
   */
  @NativeQuery(
      "SELECT 1 FROM pg_advisory_xact_lock("
          + LIMIT_LOCK_SPACE
          + ", hashtext(CAST(:unitId AS text)))")
  int lockLimit(@Param("unitId") UUID unitId);

  /** How many routes a unit keeps. */
  interface UnitCount {

    /** Returns the unit's id. */
    UUID getUnitId();

    /** Returns how many routes it keeps. */
    long getRoutes();
  }
}
