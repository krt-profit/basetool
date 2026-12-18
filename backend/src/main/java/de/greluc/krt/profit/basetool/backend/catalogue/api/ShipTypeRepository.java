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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for Ship Type; the id lookups resolve the id of a merged ship type
 * (REQ-DATA-042).
 */
@Repository
public interface ShipTypeRepository
    extends LookupTableRepository<ShipType, UUID>, ShipTypeIdentityReferences {

  @Override
  @NotNull
  Optional<ShipType> findById(@NotNull UUID id);

  @Override
  boolean existsById(@NotNull UUID id);

  @Override
  @NotNull
  List<ShipType> findAllById(@NotNull Iterable<UUID> ids);

  @Override
  @NotNull
  ShipType getReferenceById(@NotNull UUID id);

  /** The advisory-lock space of the global loaner-grants lock, {@code LOAN} in ASCII. */
  int LOANER_GRANTS_LOCK_SPACE = 0x4C4F414E;

  /**
   * Takes the global loaner-grants lock exclusively for the transaction (REQ-HANGAR-031,
   * REQ-HANGAR-036): every catalogue trigger that changes what grants loaners or which types are
   * concept ships takes it at its start, through the catalogue's {@code LoanerGrantsLock}, which
   * also notes what the catalogue holds for the loaners when the trigger starts (REQ-HANGAR-013,
   * REQ-HANGAR-040), so keeping a revision, a text's mapping, applying a revision, a concept-ship
   * override, a ship-type merge and the settlement of a P4K import run one after another, each on
   * the state the one before committed, and no member-side reconcile reads a matrix or a mark that
   * is changing.
   *
   * @return always {@code 1}
   */
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock(" + LOANER_GRANTS_LOCK_SPACE + ", 0)",
      nativeQuery = true)
  int lockLoanerGrants();

  /**
   * Takes the global loaner-grants lock in shared mode for the transaction (REQ-HANGAR-036): every
   * hangar write that can change a member's loaners takes it at its start and waits while a
   * catalogue trigger holds it, so it reads the ship types and the matrix as that trigger commits
   * them; such writes do not wait for each other. A member's write bounds the wait with a
   * transaction-local {@code lock_timeout}, which fails this statement once it runs out.
   *
   * @return always {@code 1}
   */
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock_shared(" + LOANER_GRANTS_LOCK_SPACE + ", 0)",
      nativeQuery = true)
  int shareLoanerGrants();

  /** Derived Spring-Data query - returns entities matching {@code NameIgnoreCase}. */
  Optional<ShipType> findByNameIgnoreCase(String name);

  /**
   * Locks the ship types a merge joins, in id order, so no row can take a new reference to either
   * while the merge moves them (REQ-DATA-042).
   *
   * @param ids the ship types of the merge
   * @return the locked rows that still exist
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM ShipType s WHERE s.id IN :ids ORDER BY s.id")
  List<ShipType> lockMergeRows(@Param("ids") Collection<UUID> ids);

  /**
   * Sets a ship type's concept-ship override and bumps its counter in one conditional statement,
   * leaving the row {@code @Version} alone, so the check and the write cannot interleave with a
   * concurrent override change (REQ-P4K-081, ADR-0420). A {@code 0} result is a stale counter.
   *
   * @param id the ship type
   * @param override the new override
   * @param expectedVersion the override counter the caller last saw
   * @return {@code 1} when the override was changed, {@code 0} when the counter did not match
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE ShipType s SET s.conceptOverride = :override,"
          + " s.conceptOverrideVersion = s.conceptOverrideVersion + 1"
          + " WHERE s.id = :id AND s.conceptOverrideVersion = :expectedVersion")
  int changeConceptOverrideIfVersionMatches(
      @Param("id") UUID id,
      @Param("override") ConceptOverride override,
      @Param("expectedVersion") long expectedVersion);

  /**
   * Lists the ship types whose concept-ship override an administrator set to force the mark, in
   * name order (REQ-P4K-081).
   *
   * @return every ship type whose override is not {@link ConceptOverride#AUTOMATIC}
   */
  @Query(
      "SELECT s FROM ShipType s WHERE s.conceptOverride <>"
          + " de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride.AUTOMATIC"
          + " ORDER BY s.name")
  List<ShipType> findWithForcedConceptOverride();

  /**
   * Lists the ids of every concept ship type ({@link ConceptShips#isConceptShip(ShipType)}), the
   * types that may grant loaners (REQ-HANGAR-034).
   *
   * @return the ids of the concept ship types
   */
  @Query("SELECT s.id FROM ShipType s WHERE s.id IN" + ConceptShipJpql.CONCEPT_SHIP_TYPE_IDS)
  List<UUID> findConceptShipIds();

  /**
   * Lists the ship types the applied loaner matrix revision marks today (REQ-HANGAR-032).
   *
   * @return the ids of every ship type whose {@code loaner_matrix_grants} is set
   */
  @Query("SELECT s.id FROM ShipType s WHERE s.loanerMatrixGrants = true")
  List<UUID> findIdsWithLoanerMatrixGrants();

  /**
   * Lists the ship types holding a P4K GUID, which a P4K write notes before and after it moves
   * GUIDs (REQ-P4K-081, REQ-HANGAR-036).
   *
   * @return the ids of every ship type whose {@code p4k_uuid} is set
   */
  @Query("SELECT s.id FROM ShipType s WHERE s.p4kUuid IS NOT NULL")
  List<UUID> findIdsWithP4kUuid();

  /**
   * Lists every ship type as the loaner pages show it beside its concept mark, which a catalogue
   * trigger notes at its start and compares at its settlement (REQ-HANGAR-040, ADR-0421 amendment
   * 3).
   *
   * @return every ship type with its name, its P4K GUID's presence and whether it is retired
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.api.ShownShipType(s.id, s.name,"
          + " CASE WHEN s.p4kUuid IS NULL THEN false ELSE true END,"
          + " CASE WHEN s.p4kDeletedAt IS NULL AND s.p4kHiddenAt IS NULL THEN false ELSE true END)"
          + " FROM ShipType s")
  List<ShownShipType> findShownShipTypes();

  /**
   * Sets or clears the loaner matrix's share of the concept mark on ship types, leaving the row
   * {@code @Version} alone so no catalogue sync's check fails on it (REQ-HANGAR-032). It leaves the
   * persistence context as it is: the caller refreshes the rows it holds.
   *
   * @param ids the ship types
   * @param grants whether the applied revision now marks them
   * @return how many rows changed
   */
  @Modifying(flushAutomatically = true)
  @Query("UPDATE ShipType s SET s.loanerMatrixGrants = :grants WHERE s.id IN :ids")
  int changeLoanerMatrixGrants(@Param("ids") Collection<UUID> ids, @Param("grants") boolean grants);

  /**
   * Writes the pledge dataset's share of the concept mark and RSI's production stage (REQ-P4K-087),
   * the only write of both columns.
   *
   * @param ids the ship types
   * @param listed whether the dataset lists them
   * @param status their production stage, {@code null} when unlisted or unknown
   * @return how many rows changed
   */
  @Modifying(flushAutomatically = true)
  @Query(
      "UPDATE ShipType s SET s.rsiPledgeListed = :listed, s.rsiProductionStatus = :status"
          + " WHERE s.id IN :ids")
  int changeRsiPledge(
      @Param("ids") Collection<UUID> ids,
      @Param("listed") boolean listed,
      @Param("status") @Nullable RsiProductionStatus status);

  /**
   * Lists the ship types the applied pledge dataset lists (REQ-P4K-087).
   *
   * @return the ids of every ship type whose {@code rsi_pledge_listed} is set
   */
  @Query("SELECT s.id FROM ShipType s WHERE s.rsiPledgeListed = true")
  List<UUID> findIdsWithRsiPledgeListed();

  /**
   * Lists the ship types holding an RSI identity whose store name is one of the given lower-cased
   * names (REQ-P4K-087, REQ-XCH-012).
   *
   * @param storeNames the lower-cased store names
   * @return one pair per identity found, its lower-cased store name with its ship type
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.api.RsiStoreNameMatch("
          + " lower(i.storeName), s) FROM ShipTypeRsiIdentity i, ShipType s"
          + " WHERE s.id = i.shipTypeId AND lower(i.storeName) IN :storeNames")
  List<RsiStoreNameMatch> findByRsiStoreNames(@Param("storeNames") Collection<String> storeNames);

  /**
   * Resolution-chain step 1 (R2): match an inbound UEX vehicle DTO to an existing ship_type row via
   * the shared in-game asset UUID.
   *
   * @param externalUuid in-game asset UUID
   * @return matching {@link ShipType} if present
   */
  Optional<ShipType> findByExternalUuid(UUID externalUuid);

  /**
   * Finds the ShipType row the P4K GUID identifies; {@code p4k_uuid} is unique per kind
   * (REQ-P4K-007).
   *
   * @param p4kUuid the P4K GUID
   * @return the row, if one holds the GUID
   */
  Optional<ShipType> findByP4kUuid(UUID p4kUuid);

  /**
   * Finds the ShipType rows holding any of the P4K GUIDs; {@code p4k_uuid} is unique per kind
   * (REQ-P4K-007).
   *
   * @param p4kUuids the P4K GUIDs
   * @return the rows holding one of them, at most one per GUID
   */
  List<ShipType> findByP4kUuidIn(Collection<UUID> p4kUuids);

  /**
   * Finds a ship type by UEX's integer vehicle id, the fallback when the UEX payload carries no
   * UUID.
   *
   * @param uexVehicleId UEX integer vehicle id
   * @return matching {@link ShipType} if present
   */
  Optional<ShipType> findByUexVehicleId(Integer uexVehicleId);

  /**
   * Case-insensitive {@code class_name} lookup driving the P4K import's secondary resolution step
   * for ships (when the inbound ship carries no matching {@code external_uuid}). Returns a {@code
   * List} because {@code class_name} is not UNIQUE on {@code ship_type}; the caller enriches only
   * on an unambiguous single match and treats a multi-row result as ambiguous.
   *
   * @param className the RSI engine class name to match ignoring case
   * @return every ship whose {@code class_name} equals {@code className} ignoring case (possibly
   *     empty)
   */
  List<ShipType> findByClassNameIgnoreCase(String className);

  /**
   * Finds the ship types carrying a class name ignoring case, or, when none does, the ship type
   * holding the UEX vehicle id the {@code ship_type_uex_alias} table ties the class name to
   * (REQ-DATA-026).
   *
   * @param className the game class name
   * @return the direct matches, else the aliased UEX row, else an empty list
   */
  @Query(
      """
      SELECT s FROM ShipType s
      WHERE lower(s.className) = lower(:className)
      OR (NOT EXISTS (SELECT d FROM ShipType d WHERE lower(d.className) = lower(:className))
          AND s.uexVehicleId IN (SELECT a.uexVehicleId FROM ShipTypeUexAlias a
                                 WHERE lower(a.className) = lower(:className)))
      """)
  List<ShipType> findByClassNameOrUexAlias(@Param("className") String className);

  /**
   * Finds the ship type holding the UEX vehicle id the {@code ship_type_uex_alias} table ties a
   * class name to (REQ-DATA-026).
   *
   * @param className the game class name
   * @return the ship type holding the aliased UEX vehicle id, or empty when there is none
   */
  @Query(
      """
      SELECT s FROM ShipType s
      WHERE s.uexVehicleId IN (SELECT a.uexVehicleId FROM ShipTypeUexAlias a
                               WHERE lower(a.className) = lower(:className))
      """)
  Optional<ShipType> findByUexAliasOfClassName(@Param("className") String className);

  /**
   * Finds the ship types carrying the class name the {@code ship_type_uex_alias} table ties a UEX
   * vehicle id to (REQ-DATA-026).
   *
   * @param uexVehicleId UEX integer vehicle id
   * @return every ship type carrying the aliased class name ignoring case; empty without an alias
   */
  @Query(
      """
      SELECT s FROM ShipType s
      WHERE lower(s.className) IN (SELECT lower(a.className) FROM ShipTypeUexAlias a
                                   WHERE a.uexVehicleId = :uexVehicleId)
      """)
  List<ShipType> findByUexAliasOfVehicleId(@Param("uexVehicleId") Integer uexVehicleId);

  /**
   * Soft-deletes UEX-side ownership of every row whose {@code uex_vehicle_id} is set, NOT included
   * in {@code seenIds}, and whose {@code uex_deleted_at} is currently NULL. Gated by a non-empty
   * {@code seenIds} so a failed sync run does not wipe local data.
   *
   * @param seenIds UEX vehicle ids successfully processed in the current run
   * @param now timestamp to stamp on the soft-deleted rows
   * @return number of rows marked deleted
   */
  @Modifying
  @Query(
      """
      UPDATE ShipType s SET s.uexDeletedAt = :now, s.version = s.version + 1, s.updatedAt = :now
      WHERE s.uexVehicleId IS NOT NULL
      AND s.uexVehicleId NOT IN :seenIds
      AND s.uexDeletedAt IS NULL
      """)
  int markUexDeletedExcept(
      @Param("seenIds") Collection<Integer> seenIds, @Param("now") Instant now);

  /**
   * Soft-deletes SC Wiki ownership of every ship type the Wiki has written ({@code scwiki_synced_at
   * IS NOT NULL}) that is not in {@code seenExternalUuids} and not already marked. Callers pass a
   * non-empty seen set so a failed Wiki fetch never wipes the merge state.
   *
   * <p>Gated on {@code scwiki_synced_at} rather than {@code external_uuid}, because UEX-only
   * vehicles carry an {@code external_uuid} too.
   *
   * @param seenExternalUuids the external UUIDs the Wiki vehicle sync touched this run
   * @param now timestamp to stamp on the soft-deleted rows
   * @return number of rows marked deleted
   */
  @Modifying
  @Query(
      """
      UPDATE ShipType s SET s.scwikiDeletedAt = :now, s.version = s.version + 1, s.updatedAt = :now
      WHERE s.scwikiSyncedAt IS NOT NULL
      AND s.externalUuid NOT IN :seenExternalUuids
      AND s.scwikiDeletedAt IS NULL
      """)
  int markScwikiDeletedExcept(
      @Param("seenExternalUuids") Collection<UUID> seenExternalUuids, @Param("now") Instant now);

  /**
   * Lists every previously Wiki-written vehicle UUID, including existing tombstones.
   *
   * @return known Wiki vehicle identities
   */
  @Query(
      "SELECT s.externalUuid FROM ShipType s WHERE s.scwikiSyncedAt IS NOT NULL AND s.externalUuid"
          + " IS NOT NULL")
  List<UUID> findWikiLinkedVehicleUuids();

  /**
   * Restores known vehicles proven present by a complete all-asset source census.
   *
   * @param uuids verified present source identities in a bounded batch
   * @param now timestamp of the presence correction
   * @return restored rows
   */
  @Modifying
  @Query(
      """
      UPDATE ShipType s SET s.scwikiDeletedAt = NULL, s.version = s.version + 1, s.updatedAt = :now
      WHERE s.scwikiSyncedAt IS NOT NULL AND s.scwikiDeletedAt IS NOT NULL
      AND s.externalUuid IN :uuids
      """)
  int restoreWikiPresentVehicles(@Param("uuids") Collection<UUID> uuids, @Param("now") Instant now);

  /**
   * Derived Spring-Data check - returns {@code true} iff at least one row matches {@code
   * ManufacturerId}.
   */
  boolean existsByManufacturerId(UUID manufacturerId);

  /**
   * Pages the ship types the pickers offer: listed by the P4K, not hidden, not stamped by the P4K
   * sweep and not hidden through a P4K review case (REQ-P4K-013, REQ-P4K-080).
   *
   * @param pageable page request
   * @return paged offered ship types
   */
  @Query("SELECT s FROM ShipType s WHERE" + OfferedShipTypeJpql.OFFERED_SHIP)
  Page<ShipType> findOffered(Pageable pageable);

  /**
   * Pages every ship type, hidden ones included, whose name contains {@code name}
   * case-insensitively; LIKE wildcards in {@code name} match literally.
   *
   * @param name the search fragment
   * @param pageable page request
   * @return paged matching ship types
   */
  Page<ShipType> findByNameContainingIgnoreCase(String name, Pageable pageable);

  /**
   * Pages the offered ship types whose name contains {@code name} case-insensitively; LIKE
   * wildcards in {@code name} match literally.
   *
   * @param name the search fragment
   * @param pageable page request
   * @return paged matching ship types the pickers offer (REQ-P4K-013, REQ-P4K-080)
   */
  @Query(
      "SELECT s FROM ShipType s WHERE"
          + OfferedShipTypeJpql.OFFERED_SHIP
          + "AND LOWER(s.name) LIKE LOWER(CONCAT('%', :#{escape([0])}, '%'))"
          + " ESCAPE :#{escapeCharacter()}")
  Page<ShipType> searchOfferedByName(String name, Pageable pageable);

  /**
   * Pages the ship types a member may hold: the offered ones and the concept ships that are not
   * hidden (REQ-P4K-080, REQ-P4K-081).
   *
   * @param pageable page request
   * @return paged holdable ship types
   */
  @Query("SELECT s FROM ShipType s WHERE" + OfferedShipTypeJpql.HOLDABLE_SHIP)
  Page<ShipType> findHoldable(Pageable pageable);

  /**
   * Pages the holdable ship types whose name contains {@code name} case-insensitively; LIKE
   * wildcards in {@code name} match literally.
   *
   * @param name the search fragment
   * @param pageable page request
   * @return paged matching ship types a member may hold (REQ-P4K-080)
   */
  @Query(
      "SELECT s FROM ShipType s WHERE"
          + OfferedShipTypeJpql.HOLDABLE_SHIP
          + "AND LOWER(s.name) LIKE LOWER(CONCAT('%', :#{escape([0])}, '%'))"
          + " ESCAPE :#{escapeCharacter()}")
  Page<ShipType> searchHoldableByName(String name, Pageable pageable);

  /**
   * The UEX vehicle id and local id of every ship type that carries one, in one query — the item
   * sync resolves each vehicle-bound item's ship type against the resulting map (BE-PERF-09).
   *
   * @return one (UEX vehicle id, ship type id) row per ship type with a UEX vehicle id
   */
  @Query(
      "SELECT s.uexVehicleId AS uexId, s.id AS id FROM ShipType s WHERE s.uexVehicleId IS NOT NULL")
  List<UexKeyRef> findUexVehicleRefs();

  /**
   * Lists the ship types that carry a UEX store URL, for the P4K store-slug cross-check
   * (REQ-P4K-031).
   *
   * @return every ship type with a {@code url_store}
   */
  List<ShipType> findByUrlStoreIsNotNull();

  /**
   * Pairs each P4K variant class name with the ship type of its group base, for the class-name step
   * of ship-type matching (REQ-P4K-032).
   *
   * @return one (variant class name, base ship type id) row per variant whose base has a row
   */
  @Query(
      """
      SELECT v.className AS className, s.id AS id FROM ShipTypeP4kVariant v, ShipType s
      WHERE s.p4kUuid = v.baseUuid
      """)
  List<ClassNameKeyRef> findVariantBaseRefs();

  /**
   * Pairs each UEX vehicle id of the {@code ship_type_uex_alias} table with the ship types carrying
   * its class name, for the UEX-id step of ship-type matching (REQ-DATA-026, REQ-P4K-032).
   *
   * @return one (UEX vehicle id, ship type id) row per alias and ship type carrying its class name
   */
  @Query(
      """
      SELECT a.uexVehicleId AS uexId, s.id AS id FROM ShipTypeUexAlias a, ShipType s
      WHERE lower(s.className) = lower(a.className)
      """)
  List<UexKeyRef> findUexAliasRefs();
}
