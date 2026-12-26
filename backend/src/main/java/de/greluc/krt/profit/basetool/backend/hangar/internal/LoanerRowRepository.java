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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The reads and writes of the loaner reconciler on the {@code ship} table (REQ-HANGAR-035,
 * REQ-HANGAR-036): the members' own ships as the grant rule reads them, their loaner rows, the
 * insert of a new loaner against the unique index, the per-member loaner lock and the bound of the
 * loaner-grants lock wait, and the possible former loaners a new loaner points to (REQ-HANGAR-043).
 */
interface LoanerRowRepository extends Repository<Ship, UUID> {

  /** The advisory-lock space of the per-member loaner locks, {@code LNRM} in ASCII. */
  int MEMBER_LOANERS_LOCK_SPACE = 0x4C4E524D;

  /** The JPQL path of the loaner origin. */
  String LOANER = " de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin.LOANER ";

  /**
   * Takes one per-member loaner lock exclusively for the transaction; the key is the member's id
   * hashed, so two members may share a lock, which only makes them wait for each other.
   *
   * @param key the member's lock key
   * @return always {@code 1}
   */
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock(" + MEMBER_LOANERS_LOCK_SPACE + ", :key)",
      nativeQuery = true)
  int lockMemberLoaners(@Param("key") int key);

  /**
   * Takes a member's loaner lock for the transaction if no other transaction holds it.
   *
   * @param key the member's key, as {@link #lockMemberLoaners(int)} takes it
   * @return whether the transaction holds the lock now
   */
  @Query(
      value = "SELECT pg_try_advisory_xact_lock(" + MEMBER_LOANERS_LOCK_SPACE + ", :key)",
      nativeQuery = true)
  boolean tryLockMemberLoaners(@Param("key") int key);

  /**
   * Reads the transaction's {@code lock_timeout}, so a bounded lock wait can put it back.
   *
   * @return the setting as PostgreSQL prints it, {@code 0} when lock waits are unbounded
   */
  @Query(value = "SELECT current_setting('lock_timeout')", nativeQuery = true)
  String currentLockTimeout();

  /**
   * Sets {@code lock_timeout} for the rest of the transaction ({@code set_config} with {@code
   * is_local}); it reverts when the transaction ends.
   *
   * @param timeout the setting, such as {@code 1500ms}
   * @return the setting now in force
   */
  @Query(value = "SELECT set_config('lock_timeout', :timeout, true)", nativeQuery = true)
  String changeLockTimeout(@Param("timeout") String timeout);

  /**
   * Lists the members' own ships as the grant rule reads them: id, owner, type and unit.
   *
   * @param owners the members, not empty
   * @return one row per ship that is no loaner
   */
  @Query(
      "SELECT new"
          + " de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerRowRepository$HeldShip("
          + "s.id, s.owner.id, s.shipType.id, o.id) FROM Ship s LEFT JOIN s.owningOrgUnit o"
          + " WHERE s.owner.id IN :owners AND"
          + ShipRepository.NOT_LOANER)
  List<HeldShip> findHeldShips(@Param("owners") Collection<UUID> owners);

  /**
   * Lists the members' loaner rows.
   *
   * @param owners the members, not empty
   * @return one row per loaner, by row id
   */
  @Query(
      "SELECT new"
          + " de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerRowRepository$LoanerRow("
          + "s.id, s.owner.id, s.shipType.id, s.loanerGrantingTypes) FROM Ship s"
          + " WHERE s.owner.id IN :owners AND s.origin ="
          + LOANER
          + "ORDER BY s.id")
  List<LoanerRow> findLoanerRows(@Param("owners") Collection<UUID> owners);

  /**
   * Rewrites a loaner's granting types, which brings it into the exchange's loaner feed through the
   * ship trigger (REQ-XCH-058); its version stays, since no member wrote it.
   *
   * @param id the loaner row
   * @param grantingTypes the granting types, a {@code uuid[]} literal ({@link UuidArrayLiteral})
   * @return {@code 1} when the row was rewritten
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          "UPDATE ship SET loaner_granting_types = CAST(:grantingTypes AS uuid[])"
              + " WHERE id = :id AND origin = 'LOANER'",
      nativeQuery = true)
  int rewriteGrantingTypes(@Param("id") UUID id, @Param("grantingTypes") String grantingTypes);

  /**
   * Lists which of the given members hold a loaner of one type.
   *
   * @param shipTypeId the loaner type
   * @param owners the members, not empty
   * @return the members among them holding one
   */
  @Query(
      "SELECT s.owner.id FROM Ship s WHERE s.shipType.id = :shipTypeId AND s.owner.id IN :owners"
          + " AND s.origin ="
          + LOANER)
  List<UUID> findOwnersHoldingLoaner(
      @Param("shipTypeId") UUID shipTypeId, @Param("owners") Collection<UUID> owners);

  /**
   * Lists every ship type a member holds a ship of that is no loaner.
   *
   * @return the distinct ship type ids
   */
  @Query("SELECT DISTINCT s.shipType.id FROM Ship s WHERE" + ShipRepository.NOT_LOANER)
  List<UUID> findHeldShipTypeIds();

  /**
   * Lists the members who hold a ship of one of the given types that is no loaner.
   *
   * @param shipTypeIds the ship types, not empty
   * @return the distinct member ids
   */
  @Query(
      "SELECT DISTINCT s.owner.id FROM Ship s WHERE s.shipType.id IN :shipTypeIds AND"
          + ShipRepository.NOT_LOANER)
  List<UUID> findOwnersOfShipTypes(@Param("shipTypeIds") Collection<UUID> shipTypeIds);

  /**
   * Lists the members who hold at least one loaner.
   *
   * @return the distinct member ids
   */
  @Query("SELECT DISTINCT s.owner.id FROM Ship s WHERE s.origin =" + LOANER)
  List<UUID> findLoanerOwners();

  /**
   * Lists the members' possible former loaners of the given types (REQ-HANGAR-015, REQ-HANGAR-043):
   * own ships an import locked to {@code PLEDGE} that carry no pledge id. An import-locked ship
   * reads as {@code PLEDGE}, so none of them reads as bought in-game.
   *
   * @param owners the members, not empty
   * @param shipTypeIds the loaner types, not empty
   * @return one row per such ship
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.hangar.internal"
          + ".LoanerRowRepository$FormerLoaner(s.id, s.owner.id, s.shipType.id) FROM Ship s"
          + " WHERE s.owner.id IN :owners AND s.shipType.id IN :shipTypeIds"
          + " AND s.originLocked = TRUE AND s.pledgeId IS NULL AND"
          + ShipRepository.NOT_LOANER)
  List<FormerLoaner> findFormerLoaners(
      @Param("owners") Collection<UUID> owners, @Param("shipTypeIds") Collection<UUID> shipTypeIds);

  /**
   * Counts one member's loaners.
   *
   * @param owner the member
   * @return how many loaners the member holds
   */
  @Query("SELECT COUNT(s) FROM Ship s WHERE s.owner.id = :owner AND s.origin =" + LOANER)
  long countLoanersOf(@Param("owner") UUID owner);

  /**
   * Inserts a new loaner, not fitted, with no name, insurance or pledge data, unless the member
   * already holds one of the type ({@code uq_ship_loaner_per_owner_and_type}).
   *
   * @param id the new row's id
   * @param owner the member
   * @param shipTypeId the loaner type
   * @param locationId the member's home location, or {@code null}
   * @param orgUnitId the preset org unit, or {@code null} for none
   * @param grantingTypes the types of the member's ships that grant it, a {@code uuid[]} literal
   *     ({@link UuidArrayLiteral})
   * @param now the insert's time
   * @return {@code 1} when inserted, {@code 0} when the member already held one
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          INSERT INTO ship (id, version, created_at, updated_at, ship_type_id, location_id, fitted,
                            owner_id, owning_org_unit_id, owning_org_unit_version, origin,
                            origin_locked, loaner_granting_types)
          VALUES (:id, 0, :now, :now, :shipTypeId, CAST(:locationId AS uuid), FALSE, :owner,
                  CAST(:orgUnitId AS uuid), 0, 'LOANER', FALSE, CAST(:grantingTypes AS uuid[]))
          ON CONFLICT (owner_id, ship_type_id) WHERE origin = 'LOANER' DO NOTHING
          """,
      nativeQuery = true)
  int insertLoaner(
      @Param("id") UUID id,
      @Param("owner") UUID owner,
      @Param("shipTypeId") UUID shipTypeId,
      @Param("locationId") @Nullable UUID locationId,
      @Param("orgUnitId") @Nullable UUID orgUnitId,
      @Param("grantingTypes") String grantingTypes,
      @Param("now") Instant now);

  /**
   * Lists the ship types of one member's hangar, each with whether it is the type of the member's
   * own ships or of a loaner, for the relation between the loaners and their granting ships
   * (REQ-HANGAR-042).
   *
   * @param owner the member
   * @return one row per type and kind
   */
  @Query(
      "SELECT DISTINCT new"
          + " de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerRowRepository$HangarType("
          + "t, CASE WHEN s.origin ="
          + LOANER
          + "THEN TRUE ELSE FALSE END) FROM Ship s JOIN s.shipType t WHERE s.owner.id = :owner")
  List<HangarType> findHangarTypes(@Param("owner") UUID owner);

  /**
   * One ship type of a member's hangar.
   *
   * @param shipType the type
   * @param loaner whether it is the type of a loaner, not of an own ship
   */
  record HangarType(@NotNull ShipType shipType, boolean loaner) {}

  /**
   * One ship of a member as the grant rule reads it.
   *
   * @param shipId the ship
   * @param ownerId the member
   * @param shipTypeId the ship's type
   * @param orgUnitId the ship's org unit, or {@code null} for none
   */
  record HeldShip(
      @NotNull UUID shipId,
      @NotNull UUID ownerId,
      @NotNull UUID shipTypeId,
      @Nullable UUID orgUnitId) {}

  /**
   * One loaner row of a member.
   *
   * @param shipId the row's id
   * @param ownerId the member
   * @param shipTypeId the loaner type
   * @param grantingTypes the granting types the reconciler last stored on the row
   */
  record LoanerRow(
      @NotNull UUID shipId,
      @NotNull UUID ownerId,
      @NotNull UUID shipTypeId,
      @Nullable List<UUID> grantingTypes) {}

  /**
   * One own ship of a member that is probably a former loaner an import created.
   *
   * @param shipId the ship
   * @param ownerId the member
   * @param shipTypeId the ship's type, a loaner type
   */
  record FormerLoaner(@NotNull UUID shipId, @NotNull UUID ownerId, @NotNull UUID shipTypeId) {}
}
