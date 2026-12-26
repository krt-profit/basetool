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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShipJpql;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for Ship. */
@Repository
public interface ShipRepository
    extends JpaRepository<Ship, UUID>, ShipRepositoryAssignmentLockFragment, OwnedShipLocks {

  /** The JPQL constructor of a {@link ShipTypeCounts} row. */
  String SHIP_TYPE_COUNTS =
      "de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository$ShipTypeCounts";

  /** The JPQL path of the loaner origin, the one spelling every fragment uses. */
  String LOANER_ORIGIN = " de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin.LOANER ";

  /**
   * The ship aliased {@code s} is no loaner the system keeps (REQ-HANGAR-035): the exchange's ship
   * reads and writes and the hangar import see only the member's own ships.
   */
  String NOT_LOANER = " s.origin <>" + LOANER_ORIGIN;

  /** The ship aliased {@code s} is a loaner the system keeps (REQ-HANGAR-035). */
  String IS_LOANER = " s.origin =" + LOANER_ORIGIN;

  /**
   * A member's own ships with their type, location and org unit, as the exchange reads them; a
   * loaner is never among them (REQ-XCH-017).
   */
  String EXCHANGE_SHIPS =
      """
      SELECT new
      de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository$ExchangeShipRow(
      s.id, s.version, s.name, t.id, t.name, s.insurance, l.id, l.name, c.idCity,
      st.idSpaceStation, s.fitted, o, s.owningOrgUnitVersion, s.origin, s.originLocked)
      FROM Ship s JOIN s.shipType t LEFT JOIN s.location l
      LEFT JOIN l.city c LEFT JOIN l.spaceStation st LEFT JOIN s.owningOrgUnit o
      WHERE s.owner.id = :member AND
      """
          + NOT_LOANER;

  /**
   * Returns one snapshot page of a member's ships, ordered by id.
   *
   * @param member the member
   * @param after the last ship delivered, or the zero id for the first page
   * @param page the page size
   * @return the ships
   */
  @Query(EXCHANGE_SHIPS + " AND s.id > :after ORDER BY s.id")
  List<ExchangeShipRow> findExchangeShips(
      @Param("member") UUID member, @Param("after") UUID after, Pageable page);

  /**
   * Returns the member's ships with the given ids, as they are now.
   *
   * @param member the member
   * @param ids the ship ids
   * @return the ships the member still owns
   */
  @Query(EXCHANGE_SHIPS + " AND s.id IN :ids")
  List<ExchangeShipRow> findExchangeShipsByIds(
      @Param("member") UUID member, @Param("ids") Collection<UUID> ids);

  /**
   * Locks one of a member's own ships for an exchange write; another member's ship and a loaner are
   * neither returned nor locked.
   *
   * @param id the ship's id
   * @param owner the member
   * @return the ship, locked for this transaction, if it exists, is no loaner and the member owns
   *     it
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM Ship s WHERE s.id = :id AND s.owner.id = :owner AND" + NOT_LOANER)
  Optional<Ship> lockOwnedById(@Param("id") UUID id, @Param("owner") UUID owner);

  /**
   * Finds an entry of a member's hangar, own ship or loaner; another member's is not returned.
   *
   * @param id the ship's id
   * @param owner the member
   * @return the ship, if it exists and the member holds it
   */
  @Query("SELECT s FROM Ship s WHERE s.id = :id AND s.owner.id = :owner")
  Optional<Ship> findHeldBy(@Param("id") UUID id, @Param("owner") UUID owner);

  /**
   * Locks what {@link #findHeldBy} finds, so that writes of what belongs to the ship queue.
   *
   * @param id the ship's id
   * @param owner the member
   * @return the ship, locked for this transaction, if it exists and the member holds it
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM Ship s WHERE s.id = :id AND s.owner.id = :owner")
  Optional<Ship> lockHeldBy(@Param("id") UUID id, @Param("owner") UUID owner);

  /**
   * Whether an id names one of a member's loaners, for the exchange's refusal {@code IS_LOANER}
   * (REQ-XCH-017); nothing is locked.
   *
   * @param id the ship's id
   * @param owner the member
   * @return {@code true} when the member holds a loaner of that id
   */
  @Query("SELECT COUNT(s) > 0 FROM Ship s WHERE s.id = :id AND s.owner.id = :owner AND" + IS_LOANER)
  boolean isLoanerOf(@Param("id") UUID id, @Param("owner") UUID owner);

  /**
   * Locks one of a member's loaners for an exchange loaner change set (REQ-XCH-060); another
   * member's loaner and an own ship are neither returned nor locked.
   *
   * @param id the loaner's id
   * @param owner the member
   * @return the loaner, locked for this transaction, if the member holds a loaner of that id
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM Ship s WHERE s.id = :id AND s.owner.id = :owner AND" + IS_LOANER)
  Optional<Ship> lockLoanerOf(@Param("id") UUID id, @Param("owner") UUID owner);

  /**
   * Locks the ships with the given ids in ascending id order, so two writers over overlapping
   * selections queue instead of deadlocking (REQ-HANGAR-010).
   *
   * @param ids the ship ids
   * @return the ships that exist, locked for this transaction, ordered by id
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM Ship s WHERE s.id IN :ids ORDER BY s.id")
  List<Ship> lockAllByIdOrderById(@Param("ids") Collection<UUID> ids);

  /**
   * Locks every ship of one owner in ascending id order, so an import never matches a ship that a
   * concurrent import of the same owner is matching (REQ-HANGAR-015).
   *
   * @param owner the owner's user id
   * @return the owner's ships, locked for this transaction, ordered by id
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM Ship s WHERE s.owner.id = :owner ORDER BY s.id")
  List<Ship> lockAllOwnedByOrderById(@Param("owner") UUID owner);

  /**
   * Locks every ship of a ship type in ascending id order, so a ship-type merge can move them onto
   * the ship type that stays (REQ-DATA-042).
   *
   * @param shipTypeId the ship type being merged away
   * @return its ships, locked for this transaction, ordered by id
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM Ship s WHERE s.shipType.id = :shipTypeId ORDER BY s.id")
  List<Ship> lockAllByShipTypeId(@Param("shipTypeId") UUID shipTypeId);

  /**
   * Lists every ship of a ship type without locking it, for the owners a change of the type's
   * concept mark tells (REQ-HANGAR-030).
   *
   * @param shipTypeId the ship type
   * @return its ships, ordered by id
   */
  @Query("SELECT s FROM Ship s WHERE s.shipType.id = :shipTypeId ORDER BY s.id")
  List<Ship> findAllByShipTypeId(@Param("shipTypeId") UUID shipTypeId);

  /**
   * The ships a patch wipe removes (REQ-PATCH-015): bought in-game by the owner's choice, never a
   * ship whose origin an import or a pledge id locked, created before the cutoff or undated.
   */
  String PATCH_WIPEABLE =
      """
      s.originLocked = false
      AND s.origin = de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin.IN_GAME
      AND (s.createdAt < :cutoff OR s.createdAt IS NULL)
      """;

  /**
   * Counts the ships a patch wipe with the given live time removes.
   *
   * @param cutoff the patch's live time
   * @return the number of ships
   */
  @Query("SELECT COUNT(s) FROM Ship s WHERE " + PATCH_WIPEABLE)
  long countPatchWipeable(@Param("cutoff") Instant cutoff);

  /**
   * Counts the members who own a ship a patch wipe with the given live time removes.
   *
   * @param cutoff the patch's live time
   * @return the number of distinct owners
   */
  @Query("SELECT COUNT(DISTINCT s.owner.id) FROM Ship s WHERE " + PATCH_WIPEABLE)
  long countPatchWipeableOwners(@Param("cutoff") Instant cutoff);

  /**
   * Lists the ships a patch wipe with the given live time removes, without locking them.
   *
   * @param cutoff the patch's live time
   * @return the ship ids
   */
  @Query("SELECT s.id FROM Ship s WHERE " + PATCH_WIPEABLE)
  Set<UUID> findPatchWipeableIds(@Param("cutoff") Instant cutoff);

  /**
   * Lists the members who own a ship a patch wipe with the given live time removes, without locking
   * a ship.
   *
   * @param cutoff the patch's live time
   * @return the distinct owner ids
   */
  @Query("SELECT DISTINCT s.owner.id FROM Ship s WHERE " + PATCH_WIPEABLE)
  List<UUID> findPatchWipeableOwnerIds(@Param("cutoff") Instant cutoff);

  /**
   * Locks the ships a patch wipe with the given live time removes, in ascending id order.
   *
   * @param cutoff the patch's live time
   * @return the ships, locked for this transaction, ordered by id
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM Ship s WHERE " + PATCH_WIPEABLE + " ORDER BY s.id")
  List<Ship> lockPatchWipeable(@Param("cutoff") Instant cutoff);

  /**
   * Counts a member's own ships, the mass-change guard's denominator of the exchange's ship change
   * sets (REQ-XCH-021); loaners are not counted.
   *
   * @param owner the member
   * @return the number of ships the member owns, concept ships included
   */
  @Query("SELECT COUNT(s) FROM Ship s WHERE s.owner.id = :owner AND" + NOT_LOANER)
  long countOwnedBy(@Param("owner") UUID owner);

  /**
   * The ship aliased {@code s} is a loaner its holder hid (REQ-HANGAR-044): a hide mark of its
   * owner names its type. It is the one fragment every reader filters hidden loaners through; it
   * reads ids only and names nothing of the query around it.
   */
  String HIDDEN_LOANER =
      " ("
          + IS_LOANER
          + " AND EXISTS (SELECT hideMark FROM LoanerHideMark hideMark"
          + " WHERE hideMark.ownerId = s.owner.id AND hideMark.shipTypeId = s.shipType.id)) ";

  /**
   * The ship aliased {@code s} counts and is offered: it is no loaner its holder hid
   * (REQ-HANGAR-044).
   */
  String NOT_HIDDEN_LOANER = " NOT" + HIDDEN_LOANER;

  /**
   * The ship aliased {@code s} is of no concept type, which carries no fitted mark (REQ-HANGAR-002,
   * -007, -016). The fragment reads the type's id only, so a bulk update can use it.
   */
  String NOT_CONCEPT_SHIP = " s.shipType.id NOT IN" + ConceptShipJpql.CONCEPT_SHIP_TYPE_IDS;

  /**
   * The ship aliased {@code s} counts in a readiness: it is of no concept type and no hidden loaner
   * (REQ-HANGAR-002, -016, -044).
   */
  String COUNTS_FOR_READINESS = NOT_CONCEPT_SHIP + "AND" + NOT_HIDDEN_LOANER;

  /**
   * The fitted ships an officer's fitted reset clears (REQ-HANGAR-007): a concept ship is skipped,
   * a hidden loaner is cleared with the rest; the fragment ends in {@code AND}, ready for the
   * scope.
   */
  String FITTED_FOR_RESET = " s.fitted = true AND" + NOT_CONCEPT_SHIP + "AND ";

  /**
   * Whether a ship is a loaner its holder hid (REQ-HANGAR-044), for the unit write that refuses to
   * assign one; nothing is locked.
   *
   * @param id the ship's id
   * @return {@code true} when the ship is a hidden loaner
   */
  @Query("SELECT COUNT(s) > 0 FROM Ship s WHERE s.id = :id AND" + HIDDEN_LOANER)
  boolean isHiddenLoaner(@Param("id") UUID id);

  /**
   * Whether a ship is of a concept type (REQ-P4K-080), read from the database rather than from a
   * ship type the persistence context holds, for the unit write that refuses to assign one; nothing
   * is locked.
   *
   * @param id the ship's id
   * @return {@code true} when the ship's type is a concept ship
   */
  @Query(
      "SELECT COUNT(s) > 0 FROM Ship s WHERE s.id = :id AND s.shipType.id IN"
          + ConceptShipJpql.CONCEPT_SHIP_TYPE_IDS)
  boolean isConceptShip(@Param("id") UUID id);

  /**
   * The name of a ship's type, read from the database rather than from a ship type the persistence
   * context holds, for the notice that tells the owner of an assignment (REQ-HANGAR-005); nothing
   * is locked.
   *
   * @param id the ship's id
   * @return the name of the ship's type, or empty when the ship does not exist
   */
  @Query("SELECT t.name FROM Ship s JOIN s.shipType t WHERE s.id = :id")
  Optional<String> findShipTypeName(@Param("id") UUID id);

  /**
   * Picks the hidden loaners out of the given hangar entries (REQ-HANGAR-044), for the marks of one
   * page of the hangar lists and the selection of a hide or show; nothing is locked.
   *
   * @param ids the entries, not empty
   * @return the ids of the hidden loaners among them
   */
  @Query("SELECT s.id FROM Ship s WHERE s.id IN :ids AND" + HIDDEN_LOANER)
  List<UUID> findHiddenLoanerIds(@Param("ids") Collection<UUID> ids);

  /**
   * Counts a member's shown loaners, the mass-change guard's denominator of the exchange's loaner
   * change sets, which count a hide as a removal (REQ-XCH-060).
   *
   * @param owner the member
   * @return the number of loaners the member holds and has not hidden
   */
  @Query(
      "SELECT COUNT(s) FROM Ship s WHERE s.owner.id = :owner AND"
          + IS_LOANER
          + " AND"
          + NOT_HIDDEN_LOANER)
  long countShownLoanersOf(@Param("owner") UUID owner);

  /**
   * Counts a member's ships that count in a readiness and the fitted ones among them in one
   * statement (REQ-HANGAR-016); a concept ship counts in neither.
   *
   * @param owner the member
   * @param locationId the storage place the ships lie at, or {@code null} for every place
   *     (REQ-HANGAR-045)
   * @return the totals; zero for a member without such ships
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.hangar.api.ShipReadinessDto(COUNT(s),"
          + " COALESCE(SUM(CASE WHEN s.fitted = true THEN 1L ELSE 0L END), 0L))"
          + " FROM Ship s WHERE s.owner.id = :owner AND"
          + COUNTS_FOR_READINESS
          + LOCATION_FILTER)
  ShipReadinessDto readinessOf(
      @Param("owner") UUID owner, @Param("locationId") @Nullable UUID locationId);

  /**
   * Flips the {@code fitted} flag back to {@code false} on every ship; used by the fleet-import
   * flow as the first step before re-applying the freshly imported fitted set. {@code
   * clearAutomatically = true} flushes the persistence context so subsequent saves in the same
   * transaction do not collide with stale {@code @Version} state.
   */
  @Modifying(clearAutomatically = true)
  @Query("UPDATE Ship s SET s.fitted = false")
  void resetAllFitted();

  /**
   * Sets a ship's owning org unit and bumps its unit counter in one conditional statement, leaving
   * the row {@code @Version} untouched (ADR-0258). Zero rows means the counter moved on, a
   * conflict.
   *
   * @param shipId the ship
   * @param orgUnit the new owning org unit, or {@code null} for none
   * @param expectedVersion the unit counter the caller last saw
   * @return {@code 1} when the unit was changed, {@code 0} when the counter did not match
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE Ship s SET s.owningOrgUnit = :orgUnit,"
          + " s.owningOrgUnitVersion = s.owningOrgUnitVersion + 1"
          + " WHERE s.id = :shipId AND s.owningOrgUnitVersion = :expectedVersion")
  int changeOwningOrgUnitIfVersionMatches(
      @Param("shipId") UUID shipId,
      @Param("orgUnit") @Nullable OrgUnit orgUnit,
      @Param("expectedVersion") long expectedVersion);

  /**
   * OrgUnit-scoped variant of {@link #resetAllFitted()}: clears the {@code fitted} flag only on
   * ships within the caller's scope triple, leaving out the ships the relocation lock keeps from
   * the caller (REQ-PATCH-023).
   *
   * @param isAdminAllScope {@code true} iff the caller is admin without an active selection
   * @param activeOrgUnitId pinned OrgUnit id, or {@code null}
   * @param memberOrgUnitIds the union of OrgUnits the caller belongs to (non-admin path)
   * @param lockedOwners the owners whose ships from before {@code lockedBefore} stay as they are
   * @param lockedBefore the open phase's live time, or {@code null} when nothing is locked
   * @return how many fitted ships were cleared; ships already unfitted are not counted
   */
  @Modifying(clearAutomatically = true)
  @Query(
      "UPDATE Ship s SET s.fitted = false WHERE"
          + FITTED_FOR_RESET
          + ShipScope.TRIPLE
          + ShipRelocationScope.UNLOCKED)
  int resetAllFittedScoped(
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds,
      @Param("lockedOwners") Collection<UUID> lockedOwners,
      @Param("lockedBefore") @Nullable Instant lockedBefore);

  /**
   * Counts, per owner, the fitted ships {@link #resetAllFittedScoped} is about to clear
   * (REQ-HANGAR-007).
   *
   * @param isAdminAllScope {@code true} iff the caller is admin without an active selection
   * @param activeOrgUnitId pinned OrgUnit id, or {@code null}
   * @param memberOrgUnitIds the union of OrgUnits the caller belongs to (non-admin path)
   * @param lockedOwners the owners whose ships from before {@code lockedBefore} are left out
   * @param lockedBefore the open phase's live time, or {@code null} when nothing is locked
   * @return one row per owner with at least one fitted ship in scope
   */
  @Query(
      "SELECT s.owner.id AS ownerId, COUNT(s) AS shipCount FROM Ship s WHERE"
          + FITTED_FOR_RESET
          + ShipScope.TRIPLE
          + ShipRelocationScope.UNLOCKED
          + " GROUP BY s.owner.id")
  List<OwnerShipCount> countFittedByOwnerScoped(
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds,
      @Param("lockedOwners") Collection<UUID> lockedOwners,
      @Param("lockedBefore") @Nullable Instant lockedBefore);

  /**
   * Lists the org units of the fitted ships {@link #resetAllFittedScoped} is about to clear, for
   * the unit hangar live sync (ADR-0260).
   *
   * @param isAdminAllScope {@code true} iff the caller is admin without an active selection
   * @param activeOrgUnitId pinned OrgUnit id, or {@code null}
   * @param memberOrgUnitIds the union of OrgUnits the caller belongs to (non-admin path)
   * @param lockedOwners the owners whose ships from before {@code lockedBefore} are left out
   * @param lockedBefore the open phase's live time, or {@code null} when nothing is locked
   * @return the distinct org unit ids; ships without a unit are left out
   */
  @Query(
      "SELECT DISTINCT s.owningOrgUnit.id FROM Ship s WHERE s.owningOrgUnit IS NOT NULL AND"
          + FITTED_FOR_RESET
          + ShipScope.TRIPLE
          + ShipRelocationScope.UNLOCKED)
  List<UUID> findFittedOrgUnitIdsScoped(
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds,
      @Param("lockedOwners") Collection<UUID> lockedOwners,
      @Param("lockedBefore") @Nullable Instant lockedBefore);

  /**
   * Lists the org units an owner's ships belong to, for the unit hangar live sync (ADR-0260).
   *
   * @param ownerId the owner
   * @return the distinct org unit ids; ships without a unit are left out
   */
  @Query(
      "SELECT DISTINCT s.owningOrgUnit.id FROM Ship s"
          + " WHERE s.owner.id = :ownerId AND s.owningOrgUnit IS NOT NULL")
  List<UUID> findOrgUnitIdsByOwnerId(@Param("ownerId") UUID ownerId);

  /** Row of {@link #countFittedByOwnerScoped}: an owner and how many of their ships it counts. */
  interface OwnerShipCount {

    /**
     * The ships' owner.
     *
     * @return the owner id
     */
    UUID getOwnerId();

    /**
     * How many ships of the owner the query counted.
     *
     * @return the count, at least one
     */
    long getShipCount();
  }

  /**
   * Bulk-sets the location of every ship owned by {@code ownerId}, backing the hangar "set home
   * location" action.
   *
   * <p>Advances every updated ship's {@code @Version}, so a form opened before answers a stale edit
   * with a conflict; clears the persistence context so later reads in the same transaction see the
   * new state.
   *
   * @param ownerId the owning user id whose ships are updated
   * @param location the location to set on every matching ship
   * @return the number of ships updated
   */
  @Modifying(clearAutomatically = true)
  @Query(
      "UPDATE Ship s SET s.location = :location, s.version = s.version + 1"
          + " WHERE s.owner.id = :ownerId")
  int setLocationForOwner(@Param("ownerId") UUID ownerId, @Param("location") Location location);

  /**
   * Deletes the whole hangar of the given owner as part of the hard account deletion
   * (REQ-DATA-008).
   *
   * <p>Must stay a bulk {@code DELETE}: loading the ships as managed entities before the owner row
   * is removed aborts the flush.
   *
   * @param ownerId the owner whose ships are removed; never {@code null}
   * @return the number of deleted ships, for the audit summary event
   */
  @Modifying
  @Query("DELETE FROM Ship s WHERE s.owner.id = :ownerId")
  int deleteByOwnerId(@Param("ownerId") UUID ownerId);

  /**
   * Derived Spring-Data check - returns {@code true} iff at least one row matches {@code
   * ShipTypeId}.
   */
  boolean existsByShipTypeId(UUID shipTypeId);

  /**
   * Derived Spring-Data check - returns {@code true} iff at least one row matches {@code
   * LocationId}.
   */
  boolean existsByLocationId(UUID locationId);

  /**
   * Derived Spring-Data check - returns {@code true} iff at least one row matches {@code
   * OwnerIdAndShipTypeId}.
   */
  boolean existsByOwnerIdAndShipTypeId(UUID ownerId, UUID shipTypeId);

  /**
   * Whether a ship exists and belongs to a member.
   *
   * @param id the ship's id
   * @param ownerId the member
   * @return {@code true} when the member owns that ship
   */
  boolean existsByIdAndOwnerId(UUID id, UUID ownerId);

  /**
   * Derived Spring-Data query - returns entities matching {@code OwnerId}. Eagerly fetches the
   * configured relations via {@code @EntityGraph}.
   */
  @EntityGraph(attributePaths = {"shipType", "location", "owner", "owningOrgUnit"})
  List<Ship> findByOwnerId(UUID ownerId);

  /**
   * The personal-hangar origin filter on the effective origin: a ship locked by an import reads as
   * {@code PLEDGE} whatever origin it stores (REQ-HANGAR-017).
   */
  String EFFECTIVE_ORIGIN_FILTER =
      """
      AND (:origin IS NULL
      OR (s.originLocked = false AND s.origin = :origin)
      OR (s.originLocked = true
      AND :origin = de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin.PLEDGE))
      """;

  /**
   * The personal-hangar segment „Alle · Bereit · Nicht bereit" (REQ-HANGAR-002): fitted or unfitted
   * ships that count in a readiness; a concept ship is listed only without the filter.
   */
  String MY_SHIPS_FITTED_FILTER =
      " AND (:fitted IS NULL OR (s.fitted = :fitted AND" + COUNTS_FOR_READINESS + ")) ";

  /**
   * The personal-hangar search on ship-type or manufacturer name (REQ-HANGAR-002); a type without a
   * manufacturer still matches on its own name.
   */
  String MY_SHIPS_SEARCH =
      """
      AND (cast(:search as string) IS NULL
      OR LOWER(st.name) LIKE LOWER(CONCAT('%', cast(:search as string), '%')) ESCAPE '\\'
      OR LOWER(m.name) LIKE LOWER(CONCAT('%', cast(:search as string), '%')) ESCAPE '\\'
      )
      """;

  /**
   * The personal-hangar filter „Alle · Schiffe · Loaner" (REQ-HANGAR-042): {@code true} lists the
   * loaners only, {@code false} the member's own ships only, {@code null} both.
   */
  String MY_SHIPS_KIND_FILTER =
      " AND (:loaners IS NULL OR (:loaners = true AND"
          + IS_LOANER
          + ") OR (:loaners = false AND"
          + NOT_LOANER
          + ")) ";

  /**
   * The personal-hangar switch „Ausgeblendete Loaner zeigen" (REQ-HANGAR-044): {@code false} leaves
   * the hidden loaners out, {@code true} lists them only, {@code null} lists every entry.
   */
  String MY_SHIPS_VISIBILITY_FILTER =
      " AND (:hidden IS NULL OR (:hidden = true AND"
          + HIDDEN_LOANER
          + ") OR (:hidden = false AND"
          + NOT_HIDDEN_LOANER
          + ")) ";

  /** The personal-hangar location filter (REQ-HANGAR-045); a loaner is read at its own place. */
  String LOCATION_FILTER = " AND (:locationId IS NULL OR s.location.id = :locationId) ";

  /**
   * The personal-hangar order of REQ-HANGAR-002, a type's loaner after the member's own ships of
   * that type (REQ-HANGAR-042), with the row id as the stable tiebreaker.
   */
  String MY_SHIPS_ORDER =
      " ORDER BY LOWER(COALESCE(m.name, '')) ASC, LOWER(COALESCE(st.name, '')) ASC,"
          + " CASE WHEN"
          + IS_LOANER
          + "THEN 1 ELSE 0 END ASC,"
          + " CASE WHEN s.insurance = 'LTI' THEN 1"
          + " WHEN s.insurance IS NULL OR s.insurance = '0' THEN 3 ELSE 2 END ASC,"
          + " CASE WHEN s.insurance IS NULL OR s.insurance = 'LTI' OR s.insurance = '0' THEN 0"
          + " ELSE cast(s.insurance as integer) END DESC,"
          + " LOWER(COALESCE(l.name, '')) ASC,"
          + " CASE WHEN s.fitted = true THEN 0 ELSE 1 END ASC,"
          + " LOWER(COALESCE(s.name, '')) ASC,"
          + " s.id ASC ";

  /**
   * One page of the calling user's own ships, ordered server-side by the hangar's multi-key
   * comparator and optionally filtered by a case-insensitive search term (REQ-HANGAR-002).
   *
   * <p>Order: manufacturer, ship type, own ships before the loaner, insurance tier (LTI, then
   * numeric by amount descending, then unset), location, fitted first, ship name, id.
   *
   * @param ownerId the owning user id; only this user's ships are returned
   * @param search optional case-insensitive ship-type/manufacturer name filter; {@code null}/blank
   *     returns every ship the user owns
   * @param fitted optional fitted filter; {@code null} returns fitted and unfitted ships
   * @param origin optional filter on the effective origin; {@code null} returns every origin
   * @param loaners optional kind filter: {@code true} the loaners only, {@code false} the own ships
   *     only, {@code null} both
   * @param hidden optional visibility filter: {@code false} leaves the hidden loaners out, {@code
   *     true} lists them only, {@code null} lists every entry
   * @param locationId optional storage-place filter; {@code null} returns the ships of every place
   * @param pageable page and size only; the ordering lives in the query, so pass it unsorted
   * @return one ordered page of the user's ships
   */
  @Query(
      value =
          """
          SELECT s FROM Ship s
          LEFT JOIN FETCH s.shipType st
          LEFT JOIN FETCH st.manufacturer m
          LEFT JOIN FETCH s.location l
          LEFT JOIN FETCH s.owner
          LEFT JOIN FETCH s.owningOrgUnit
          WHERE s.owner.id = :ownerId
          """
              + MY_SHIPS_FITTED_FILTER
              + EFFECTIVE_ORIGIN_FILTER
              + MY_SHIPS_KIND_FILTER
              + MY_SHIPS_VISIBILITY_FILTER
              + LOCATION_FILTER
              + MY_SHIPS_SEARCH
              + MY_SHIPS_ORDER,
      countQuery =
          """
          SELECT COUNT(s) FROM Ship s
          LEFT JOIN s.shipType st
          LEFT JOIN st.manufacturer m
          WHERE s.owner.id = :ownerId
          """
              + MY_SHIPS_FITTED_FILTER
              + EFFECTIVE_ORIGIN_FILTER
              + MY_SHIPS_KIND_FILTER
              + MY_SHIPS_VISIBILITY_FILTER
              + LOCATION_FILTER
              + MY_SHIPS_SEARCH)
  Page<Ship> findByOwnerIdFiltered(
      @Param("ownerId") UUID ownerId,
      @Param("search") @Nullable String search,
      @Param("fitted") @Nullable Boolean fitted,
      @Param("origin") @Nullable ShipOrigin origin,
      @Param("loaners") @Nullable Boolean loaners,
      @Param("hidden") @Nullable Boolean hidden,
      @Param("locationId") @Nullable UUID locationId,
      Pageable pageable);

  /**
   * Lists the storage places one user's ships and loaners lie at (REQ-HANGAR-045).
   *
   * @param ownerId the owning user id
   * @param hidden optional visibility filter: {@code false} leaves the hidden loaners out, {@code
   *     true} reads them only, {@code null} reads every entry
   * @return each place once, by name
   */
  @Query(
      """
      SELECT DISTINCT new de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto(
        l.id, l.name)
      FROM Ship s JOIN s.location l
      WHERE s.owner.id = :ownerId
      """
          + MY_SHIPS_VISIBILITY_FILTER
          + " ORDER BY l.name, l.id")
  List<LocationReferenceDto> findLocationsByOwnerId(
      @Param("ownerId") UUID ownerId, @Param("hidden") @Nullable Boolean hidden);

  /**
   * Counts one user's ships and loaners by the storage place they lie at (REQ-MAP-021).
   *
   * @param ownerId the owning user id
   * @param hidden optional visibility filter, as in {@link #findLocationsByOwnerId}
   * @return each place with a ship once
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount(
        s.location.id, COUNT(s))
      FROM Ship s
      WHERE s.owner.id = :ownerId AND s.location IS NOT NULL
      """
          + MY_SHIPS_VISIBILITY_FILTER
          + " GROUP BY s.location.id")
  List<MapStockCount> countByLocation(
      @Param("ownerId") UUID ownerId, @Param("hidden") @Nullable Boolean hidden);

  /**
   * Returns every ship and shown loaner owned by any of the given users, eagerly fetching the
   * relations needed for DTO projection; a loaner its holder hid is offered nowhere
   * (REQ-HANGAR-044). Unlike the {@link ShipScope#TRIPLE} queries, this is intentionally NOT
   * OrgUnit-scoped: it surfaces the ships of a mission's participants regardless of which OrgUnit
   * each participant belongs to, so a cross-OrgUnit participant's ship can be assigned to a unit.
   *
   * @param ownerIds the owner user ids to match, not empty
   * @return the ships and shown loaners of those users
   */
  @EntityGraph(attributePaths = {"shipType", "location", "owner", "owningOrgUnit"})
  @Query("SELECT s FROM Ship s WHERE s.owner.id IN :ownerIds AND" + NOT_HIDDEN_LOANER)
  List<Ship> findShownByOwnerIdIn(@Param("ownerIds") Collection<UUID> ownerIds);

  /**
   * Lists every entity. Overridden here to attach an {@code @EntityGraph}. Eagerly fetches the
   * configured relations via {@code @EntityGraph}.
   */
  @Override
  @EntityGraph(attributePaths = {"shipType", "location", "owner", "owningOrgUnit"})
  Page<Ship> findAll(Pageable pageable);

  /**
   * The unit overview's search on ship-type or manufacturer name (REQ-HANGAR-001); a type without a
   * manufacturer still matches on its own name. It reads the manufacturer joined as {@code m}.
   */
  String OVERVIEW_SEARCH =
      """
       AND (cast(:query as string) IS NULL
      OR LOWER(s.shipType.name) LIKE LOWER(CONCAT('%', cast(:query as string), '%')) ESCAPE '\\'
      OR LOWER(m.name) LIKE LOWER(CONCAT('%', cast(:query as string), '%')) ESCAPE '\\')
      """;

  /**
   * Aggregates the ships in scope by type for the squadron overview: rows of {@code [ShipType,
   * totalCount, fittedCount, loanerCount]} ordered by ship-type name. A shown loaner counts as a
   * ship of its type in its own org unit, and {@code loanerCount} says how many of a row's ships
   * are loaners (REQ-HANGAR-001); a hidden loaner counts nowhere (REQ-HANGAR-044). Concept ships
   * are left out of the rows and their counts; {@link #countConceptShipsByType} counts them
   * (REQ-P4K-081).
   *
   * <p>The count query counts distinct ship types, so the page metadata reflects groups.
   *
   * @param isAdminAllScope {@code true} iff the caller is an admin without an active selection
   * @param activeOrgUnitId the pinned OrgUnit id, or {@code null} when no pin is active
   * @param memberOrgUnitIds the union of OrgUnits the caller belongs to (non-admin, no-pin path)
   * @param query optional case-insensitive contains-filter on ship-type/manufacturer name; {@code
   *     null} returns every type in scope
   * @param pageable page request (sortable by {@code shipType.name})
   * @return one row per ship type with its counts
   */
  @Query(
      value =
          "SELECT new "
              + SHIP_TYPE_COUNTS
              + "(s.shipType, COUNT(s), SUM(CASE WHEN s.fitted = true THEN 1 ELSE 0 END),"
              + " SUM(CASE WHEN"
              + IS_LOANER
              + "THEN 1 ELSE 0 END))"
              + " FROM Ship s LEFT JOIN s.shipType.manufacturer m WHERE"
              + ShipScope.TRIPLE
              + " AND"
              + COUNTS_FOR_READINESS
              + OVERVIEW_SEARCH
              + " GROUP BY s.shipType ORDER BY s.shipType.name ASC",
      countQuery =
          """
          SELECT COUNT(DISTINCT s.shipType)
          FROM Ship s LEFT JOIN s.shipType.manufacturer m
          WHERE
          """
              + ShipScope.TRIPLE
              + " AND"
              + COUNTS_FOR_READINESS
              + OVERVIEW_SEARCH)
  Page<ShipTypeCounts> countShipsByType(
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds,
      @Param("query") @Nullable String query,
      Pageable pageable);

  /**
   * Counts the held concept ships in scope per type for the unit overview's box „Nicht flugbereit"
   * (REQ-HANGAR-001, REQ-P4K-081), under the scope and the search of {@link #countShipsByType}. The
   * rows are bounded by the number of concept types, so the read is not paged.
   *
   * @param isAdminAllScope {@code true} iff the caller is an admin without an active selection
   * @param activeOrgUnitId the pinned OrgUnit id, or {@code null} when no pin is active
   * @param memberOrgUnitIds the union of OrgUnits the caller belongs to (non-admin, no-pin path)
   * @param query optional case-insensitive contains-filter on ship-type/manufacturer name; {@code
   *     null} returns every concept type in scope
   * @return one row per concept type with ships in scope, ordered by ship-type name
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository$ShipTypeCount(
      s.shipType, COUNT(s))
      FROM Ship s LEFT JOIN s.shipType.manufacturer m
      WHERE
      """
          + ShipScope.TRIPLE
          + " AND s.shipType.id IN"
          + ConceptShipJpql.CONCEPT_SHIP_TYPE_IDS
          + OVERVIEW_SEARCH
          + " GROUP BY s.shipType ORDER BY s.shipType.name ASC")
  List<ShipTypeCount> countConceptShipsByType(
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds,
      @Param("query") @Nullable String query);

  /**
   * Lists the org units the ships of one type belong to, for the unit hangar live sync (ADR-0260).
   *
   * @param shipTypeId the ship type
   * @return the distinct org unit ids, with one {@code null} entry when a ship of the type has no
   *     unit; empty when no ship holds the type
   */
  @Query(
      "SELECT DISTINCT o.id FROM Ship s LEFT JOIN s.owningOrgUnit o"
          + " WHERE s.shipType.id = :shipTypeId")
  List<@Nullable UUID> findOrgUnitIdsByShipTypeId(@Param("shipTypeId") UUID shipTypeId);

  /**
   * Lists the org units that hold a concept ship (REQ-P4K-081) of one of the given types, for the
   * unit hangar live sync of a catalogue trigger that changed what those types grant
   * (REQ-HANGAR-013, ADR-0260).
   *
   * @param shipTypeIds the regranted ship types; a type that is no concept ship matches no ship
   * @return the distinct org unit ids, with one {@code null} entry when such a ship has no unit;
   *     empty when no member holds a concept ship of the types
   */
  @Query(
      "SELECT DISTINCT o.id FROM Ship s LEFT JOIN s.owningOrgUnit o"
          + " WHERE s.shipType.id IN :shipTypeIds AND s.shipType.id IN"
          + ConceptShipJpql.CONCEPT_SHIP_TYPE_IDS)
  List<@Nullable UUID> findOrgUnitIdsOfConceptShips(
      @Param("shipTypeIds") Collection<UUID> shipTypeIds);

  /**
   * Lists the org units that hold a concept ship (REQ-P4K-081) of one member, for the unit hangar
   * live sync of a repair that changed the member's loaners (REQ-HANGAR-013, ADR-0260).
   *
   * @param ownerId the member
   * @return the distinct org unit ids, with one {@code null} entry when such a ship has no unit;
   *     empty when the member holds no concept ship
   */
  @Query(
      "SELECT DISTINCT o.id FROM Ship s LEFT JOIN s.owningOrgUnit o"
          + " WHERE s.owner.id = :ownerId AND s.shipType.id IN"
          + ConceptShipJpql.CONCEPT_SHIP_TYPE_IDS)
  List<@Nullable UUID> findOrgUnitIdsOfConceptShipsOwnedBy(@Param("ownerId") UUID ownerId);

  /**
   * Returns the ships and shown loaners of the given types within the caller's scope, for the
   * squadron-overview drill-down; uses the same scope triple and the same hidden-loaner filter as
   * {@link #countShipsByType} so the detail rows match the aggregated counts (REQ-HANGAR-044).
   *
   * @param shipTypes the ship types to include; an empty collection yields an empty list
   * @param isAdminAllScope {@code true} iff the caller is an admin without an active selection
   * @param activeOrgUnitId the pinned OrgUnit id, or {@code null} when no pin is active
   * @param memberOrgUnitIds the union of OrgUnits the caller belongs to, consulted only on the
   *     non-admin, no-pin path
   * @return the scoped ships of those types
   */
  @EntityGraph(attributePaths = {"owner", "location", "owningOrgUnit"})
  @Query(
      "SELECT s FROM Ship s WHERE s.shipType IN :shipTypes AND "
          + ShipScope.TRIPLE
          + " AND"
          + NOT_HIDDEN_LOANER)
  List<Ship> findByShipTypeInScoped(
      @Param("shipTypes") List<ShipType> shipTypes,
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds);

  /**
   * One of a member's ships as the exchange reads it in one query, with its type, location and org
   * unit (REQ-XCH-017).
   *
   * @param id the ship's id
   * @param version the ship's optimistic-lock version, or {@code null} before its first write
   * @param name the member's name for it, or {@code null}
   * @param shipTypeId the ship type's id
   * @param shipTypeName the ship type's name
   * @param insurance {@code LTI} or the insurance months as digits, or {@code null}
   * @param locationId the location's id, or {@code null} when the ship has none
   * @param locationName the location's name, or {@code null} when the ship has none
   * @param uexCityId the UEX id of the location's city, or {@code null}
   * @param uexSpaceStationId the UEX id of the location's space station, or {@code null}
   * @param fitted whether the ship is fitted
   * @param orgUnit the org unit the ship belongs to, or {@code null} when it has none
   * @param orgUnitVersion the optimistic counter of the ship's org unit (ADR-0258)
   * @param origin the origin the owner chose
   * @param originLocked whether an import locked the origin to {@code PLEDGE} (REQ-HANGAR-017)
   */
  record ExchangeShipRow(
      UUID id,
      Long version,
      String name,
      UUID shipTypeId,
      String shipTypeName,
      String insurance,
      @Nullable UUID locationId,
      String locationName,
      Integer uexCityId,
      Integer uexSpaceStationId,
      boolean fitted,
      @Nullable OrgUnit orgUnit,
      long orgUnitVersion,
      ShipOrigin origin,
      boolean originLocked) {

    /**
     * Returns the origin the ship reads as: {@code PLEDGE} while locked, the chosen one otherwise.
     *
     * @return the effective origin
     */
    public ShipOrigin effectiveOrigin() {
      return ShipOrigin.effective(origin, originLocked);
    }
  }

  /**
   * One row of {@link #countConceptShipsByType}: a ship type and how many ships in scope hold it.
   *
   * @param shipType the ship type
   * @param count the number of its ships in scope, at least one
   */
  record ShipTypeCount(@NotNull ShipType shipType, long count) {}

  /**
   * One row of {@link #countShipsByType}: a ship type with its ships in scope.
   *
   * @param shipType the ship type
   * @param total the number of its ships in scope, at least one
   * @param fitted how many of them are fitted
   * @param loaners how many of them are loaners
   */
  record ShipTypeCounts(@NotNull ShipType shipType, long total, long fitted, long loaners) {}
}
