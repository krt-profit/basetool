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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypeJpql.OFFERED_SHIP;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kRetirementJpql.LISTED_BLUEPRINT;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kRetirementJpql.LISTED_ITEM;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kRetirementJpql.LISTED_SHOP;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kRetirementJpql.RETIRED_ITEM;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.SelectableGameItemJpql.SELECTABLE_ITEM;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.jpa.HibernateHints;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for {@link GameItem}, including the sync lookups and soft-delete sweeps.
 */
@Repository
public interface GameItemRepository
    extends JpaRepository<GameItem, UUID>, GameItemIdentityReferences {

  /** Joins an item's type and sub-type into the keys {@link #findStockable} leaves out. */
  String TYPE_KEY_SEPARATOR = ":";

  /** The game item aliased {@code gi} has a name that contains {@code :q}. */
  String NAME_MATCH = " LOWER(gi.name) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '\\' ";

  /**
   * A selectable game item aliased {@code gi} whose name contains {@code :q}: listed by the P4K and
   * not hidden as not obtainable (REQ-P4K-048).
   */
  String SELECTABLE_NAME_MATCH = SELECTABLE_ITEM + "AND" + NAME_MATCH;

  /** The game item aliased {@code gi} is the output of a listed active blueprint. */
  String ACTIVE_BLUEPRINT_OUTPUT =
      " EXISTS (SELECT 1 FROM Blueprint b WHERE b.outputItem = gi AND b.scwikiDeletedAt IS NULL AND"
          + LISTED_BLUEPRINT
          + ")";

  /**
   * The known item list of a listed shop names the game item aliased {@code gi} (REQ-P4K-044). An
   * {@code EXISTS}, so an item several shops sell stays one row of a page and of its count.
   */
  String SHOP_LISTED =
      " EXISTS (SELECT 1 FROM ShopItem si JOIN Shop s ON s.id = si.shopId"
          + " WHERE si.gameItemId = gi.id AND"
          + LISTED_SHOP
          + ")";

  /**
   * The default loadout of an offered ship type mounts the game item aliased {@code gi} on a port
   * flagged editable (REQ-P4K-084). An {@code EXISTS}, so an item several vehicles carry stays one
   * row of a page and of its count.
   */
  String EDITABLE_DEFAULT_MOUNT =
      " EXISTS (SELECT 1 FROM GameItemDefaultMount m JOIN ShipType s ON s.p4kUuid = m.vehicleGuid"
          + " WHERE m.gameItemId = gi.id AND m.editableMounts > 0 AND"
          + OFFERED_SHIP
          + ")";

  /**
   * The game item aliased {@code gi} belongs to a stocked item group: its type is one of {@code
   * :types}, or one of {@code :shopOrMountTypes} and {@link #SHOP_LISTED} or {@link
   * #EDITABLE_DEFAULT_MOUNT} holds, and its type and sub-type key is not one of {@code
   * :excludedTypeSubTypes}.
   */
  String STOCKED_ITEM =
      " ((gi.wikiType IN :types OR (gi.wikiType IN :shopOrMountTypes AND ("
          + SHOP_LISTED
          + " OR"
          + EDITABLE_DEFAULT_MOUNT
          + "))) AND CONCAT(gi.wikiType, '"
          + TYPE_KEY_SEPARATOR
          + "', COALESCE(gi.wikiSubType, '')) NOT IN :excludedTypeSubTypes)";

  /**
   * The {@code WHERE} clause of the Lager item picker: a selectable, name-matching item that is a
   * blueprint output or a stocked item.
   */
  String STOCKABLE_ITEM_FILTER =
      SELECTABLE_NAME_MATCH + " AND (" + ACTIVE_BLUEPRINT_OUTPUT + " OR" + STOCKED_ITEM + ")";

  /**
   * The {@code WHERE} clause of the stocked items no blueprint produces: a selectable,
   * name-matching stocked item that is no blueprint output.
   */
  String STOCKED_WITHOUT_BLUEPRINT_FILTER =
      SELECTABLE_NAME_MATCH + " AND NOT" + ACTIVE_BLUEPRINT_OUTPUT + " AND" + STOCKED_ITEM;

  /**
   * Builds the key {@link #findStockable} compares an item's type and sub-type with.
   *
   * @param type the item type, e.g. {@code WeaponAttachment}
   * @param subType the sub-type, e.g. {@code Magazine}
   * @return {@code type}, {@value #TYPE_KEY_SEPARATOR} and {@code subType}
   */
  @NotNull
  static String typeSubTypeKey(@NotNull String type, @NotNull String subType) {
    return type + TYPE_KEY_SEPARATOR + subType;
  }

  /**
   * Pages the selectable game items the Lager books as item stock (REQ-INV-029, REQ-P4K-048): every
   * output of a listed active blueprint, and every stocked item ({@link #STOCKED_ITEM}).
   *
   * <p>Every collection must be non-empty.
   *
   * @param q case-insensitive, LIKE-escaped name substring; must be non-null ({@code ""} = no
   *     filter)
   * @param types the item types the Lager books without a blueprint
   * @param shopOrMountTypes the item types the Lager books when a listed shop's item list names the
   *     item or an offered ship type's default loadout mounts it on an editable port
   * @param excludedTypeSubTypes {@link #typeSubTypeKey(String, String)} keys left out of both
   * @param pageable page request (whitelisted {@code name} / {@code id} sort)
   * @return a page of bookable game items
   */
  @Query(
      value =
          "SELECT gi FROM GameItem gi LEFT JOIN FETCH gi.manufacturer WHERE"
              + STOCKABLE_ITEM_FILTER,
      countQuery = "SELECT COUNT(gi) FROM GameItem gi WHERE" + STOCKABLE_ITEM_FILTER)
  Page<GameItem> findStockable(
      @Param("q") String q,
      @Param("types") Collection<String> types,
      @Param("shopOrMountTypes") Collection<String> shopOrMountTypes,
      @Param("excludedTypeSubTypes") Collection<String> excludedTypeSubTypes,
      Pageable pageable);

  /**
   * Pages the selectable game items the Lager books through their stocked item group alone: stocked
   * items ({@link #STOCKED_ITEM}) no listed active blueprint produces (ADR-0372, REQ-P4K-048).
   *
   * <p>Every collection must be non-empty.
   *
   * @param q case-insensitive, LIKE-escaped name substring; must be non-null ({@code ""} = no
   *     filter)
   * @param types the item types the Lager books without a blueprint
   * @param shopOrMountTypes the item types the Lager books when a listed shop's item list names the
   *     item or an offered ship type's default loadout mounts it on an editable port
   * @param excludedTypeSubTypes {@link #typeSubTypeKey(String, String)} keys left out of both
   * @param pageable page request (whitelisted {@code name} / {@code id} sort)
   * @return a page of stocked game items without a blueprint
   */
  @Query(
      value =
          "SELECT gi FROM GameItem gi LEFT JOIN FETCH gi.manufacturer WHERE"
              + STOCKED_WITHOUT_BLUEPRINT_FILTER,
      countQuery = "SELECT COUNT(gi) FROM GameItem gi WHERE" + STOCKED_WITHOUT_BLUEPRINT_FILTER)
  Page<GameItem> findStockedWithoutBlueprint(
      @Param("q") String q,
      @Param("types") Collection<String> types,
      @Param("shopOrMountTypes") Collection<String> shopOrMountTypes,
      @Param("excludedTypeSubTypes") Collection<String> excludedTypeSubTypes,
      Pageable pageable);

  /**
   * Tells whether a game item is a stocked item ({@link #STOCKED_ITEM}), whatever its blueprints,
   * its listing and its name.
   *
   * <p>Every collection must be non-empty.
   *
   * @param id the item
   * @param types the item types the Lager books without a blueprint
   * @param shopOrMountTypes the item types the Lager books when a listed shop's item list names the
   *     item or an offered ship type's default loadout mounts it on an editable port
   * @param excludedTypeSubTypes {@link #typeSubTypeKey(String, String)} keys left out of both
   * @return {@code true} when a stocked item group covers the item
   */
  @Query("SELECT COUNT(gi) > 0 FROM GameItem gi WHERE gi.id = :id AND" + STOCKED_ITEM)
  boolean isStockedByGroup(
      @Param("id") UUID id,
      @Param("types") Collection<String> types,
      @Param("shopOrMountTypes") Collection<String> shopOrMountTypes,
      @Param("excludedTypeSubTypes") Collection<String> excludedTypeSubTypes);

  /**
   * Pages the game items the P4K lists whose name contains {@code q}, the ones an admin hid as not
   * obtainable included, for the admin item list (REQ-P4K-048).
   *
   * @param q case-insensitive, LIKE-escaped name substring; must be non-null ({@code ""} = no
   *     filter)
   * @param pageable page request (whitelisted {@code name} / {@code id} sort)
   * @return a page of listed game items, manufacturers loaded
   */
  @Query(
      value =
          "SELECT gi FROM GameItem gi LEFT JOIN FETCH gi.manufacturer WHERE"
              + LISTED_ITEM
              + "AND"
              + NAME_MATCH,
      countQuery = "SELECT COUNT(gi) FROM GameItem gi WHERE" + LISTED_ITEM + "AND" + NAME_MATCH)
  Page<GameItem> findListedByName(@Param("q") String q, Pageable pageable);

  /**
   * Pages the game items an admin hid as not obtainable whose name contains {@code q}, the ones the
   * P4K retired since included (REQ-P4K-048).
   *
   * @param q case-insensitive, LIKE-escaped name substring; must be non-null ({@code ""} = no
   *     filter)
   * @param pageable page request (whitelisted {@code name} / {@code id} sort)
   * @return a page of unobtainable game items, manufacturers loaded
   */
  @Query(
      value =
          "SELECT gi FROM GameItem gi LEFT JOIN FETCH gi.manufacturer"
              + " WHERE gi.unobtainableSince IS NOT NULL AND"
              + NAME_MATCH,
      countQuery =
          "SELECT COUNT(gi) FROM GameItem gi WHERE gi.unobtainableSince IS NOT NULL AND"
              + NAME_MATCH)
  Page<GameItem> findUnobtainableByName(@Param("q") String q, Pageable pageable);

  /**
   * Lists the ids of the game items an admin hid as not obtainable (REQ-P4K-048).
   *
   * @return the ids, in no particular order
   */
  @Query("SELECT gi.id FROM GameItem gi WHERE gi.unobtainableSince IS NOT NULL")
  List<UUID> findUnobtainableIds();

  /**
   * Counts the game items an admin hid as not obtainable (REQ-P4K-048).
   *
   * @return the count
   */
  long countByUnobtainableSinceIsNotNull();

  /**
   * Loads the surviving item for a live or retained local id.
   *
   * @param id caller-supplied local item id
   * @return the surviving item when the id is known
   */
  @Override
  @NotNull
  Optional<GameItem> findById(@NotNull UUID id);

  /**
   * Loads distinct surviving items for a batch of live or retained local ids.
   *
   * @param ids caller-supplied local item ids
   * @return the distinct surviving items
   */
  @Override
  @NotNull
  List<GameItem> findAllById(@NotNull Iterable<UUID> ids);

  /**
   * Returns the surviving item reference for a live or retained local id.
   *
   * @param id caller-supplied local item id
   * @return the alias-resolved JPA reference
   */
  @Override
  @NotNull
  GameItem getReferenceById(@NotNull UUID id);

  /**
   * Finds a game item by its unique in-game asset UUID, the sync's primary match key.
   *
   * @param externalUuid in-game asset UUID
   * @return matching {@link GameItem} if present
   */
  Optional<GameItem> findByExternalUuid(UUID externalUuid);

  /**
   * Reads rows carrying the requested cross-source UUIDs.
   *
   * @param externalUuids the UUIDs in the review queue
   * @return the current catalogue rows
   */
  List<GameItem> findAllByExternalUuidIn(Collection<UUID> externalUuids);

  /**
   * Reads P4K UUIDs already held by catalogue rows.
   *
   * @param guids the incoming UUIDs to check
   * @return the UUIDs with current owners
   */
  @Query("SELECT item.p4kUuid FROM GameItem item WHERE item.p4kUuid IN :guids")
  List<UUID> findClaimedP4kGuids(@Param("guids") Collection<UUID> guids);

  /**
   * Reads catalogue rows for the normalized labels of prospective item merges.
   *
   * @param names case-folded names
   * @return the named catalogue rows
   */
  @Query("SELECT item FROM GameItem item WHERE LOWER(item.name) IN :names")
  List<GameItem> findAllByFoldedNames(@Param("names") Collection<String> names);

  /**
   * Reads the rows carrying one of the names as their name or their UEX name, compared ignoring
   * case and surrounding whitespace, for the UEX twin rule (REQ-DATA-044).
   *
   * @param names non-empty set of trimmed, lower-cased names
   * @return the rows carrying any of them
   */
  @Query(
      "SELECT item FROM GameItem item WHERE LOWER(TRIM(item.name)) IN :names"
          + " OR LOWER(TRIM(item.uexName)) IN :names")
  List<GameItem> findAllByFoldedNameOrUexName(@Param("names") Collection<String> names);

  /**
   * Reads the rows holding one of the game UUIDs as their P4K GUID or their external UUID, for the
   * UEX twin rule (REQ-DATA-044).
   *
   * @param uuids non-empty set of game UUIDs
   * @return the rows holding any of them
   */
  @Query(
      "SELECT item FROM GameItem item WHERE item.p4kUuid IN :uuids OR item.externalUuid IN :uuids")
  List<GameItem> findAllHoldingGameUuids(@Param("uuids") Collection<UUID> uuids);

  /**
   * Finds the GameItem row the P4K GUID identifies; {@code p4k_uuid} is unique per kind
   * (REQ-P4K-007).
   *
   * @param p4kUuid the P4K GUID
   * @return the row, if one holds the GUID
   */
  Optional<GameItem> findByP4kUuid(UUID p4kUuid);

  /**
   * Finds a row the P4K identifies by its GUID that carries no SC Wiki UUID yet, such as one the
   * P4K seeded.
   *
   * @param p4kUuid the P4K GUID
   * @return the row, if one holds the GUID and no {@code external_uuid}
   */
  Optional<GameItem> findByP4kUuidAndExternalUuidIsNull(UUID p4kUuid);

  /**
   * Finds the row a Wiki or UEX game UUID identifies: the row holding it as {@code external_uuid},
   * else a row holding it as {@code p4k_uuid} without an {@code external_uuid}, because a record's
   * P4K GUID and SC Wiki UUID are the same key (REQ-P4K-007).
   *
   * @param uuid the game UUID a Wiki or UEX record carries
   * @return the row the UUID identifies, if any
   */
  default Optional<GameItem> findBySourceUuid(UUID uuid) {
    return findByExternalUuid(uuid).or(() -> findByP4kUuidAndExternalUuidIsNull(uuid));
  }

  /**
   * Finds a game item by UEX's integer item id, the match key for UEX rows without a UUID.
   *
   * @param uexItemId UEX's integer item id
   * @return matching {@link GameItem} if present
   */
  Optional<GameItem> findByUexItemId(Integer uexItemId);

  /**
   * Locks actual catalogue rows in id order before references or source identities move.
   *
   * @param ids non-empty set of actual row ids
   * @return rows protected against concurrent foreign-key inserts and catalogue edits
   */
  default List<GameItem> lockReconciliationRows(Collection<UUID> ids) {
    fenceReferences(ids);
    return lockRows(ids);
  }

  /**
   * Keeps every new row that would name one of some items waiting until the caller's transaction
   * ends. The lock Hibernate takes for {@link LockModeType#PESSIMISTIC_WRITE}, {@code FOR NO KEY
   * UPDATE}, lets the foreign-key check of such a row pass.
   *
   * @param ids the items; never empty
   * @return the items, locked in ascending order
   */
  @Query(
      value = "SELECT id FROM game_item WHERE id IN (:ids) ORDER BY id FOR UPDATE",
      nativeQuery = true)
  List<UUID> fenceReferences(@Param("ids") Collection<UUID> ids);

  /**
   * Reads items for a write and locks them in id order.
   *
   * @param ids the items; never empty
   * @return the managed items
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT g FROM GameItem g WHERE g.id IN :ids ORDER BY g.id")
  List<GameItem> lockRows(@Param("ids") Collection<UUID> ids);

  /**
   * Reads what some items are called.
   *
   * @param ids the items; never empty
   * @return the names of the ones that exist
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.api.ItemName(g.id, g.name,"
          + " g.nameDe) FROM GameItem g WHERE g.id IN :ids")
  List<ItemName> findNames(@Param("ids") Collection<UUID> ids);

  /**
   * Holds items against a merge until the caller's transaction ends, in ascending order, as the
   * foreign-key check of a row that names them does. A merge under way is waited for. Call it
   * before locking rows a merge moves, because a merge locks its items first. Of the caller's
   * pending changes it flushes only those to items.
   *
   * @param ids the items about to be named; never empty
   * @return the ones that still exist
   */
  @Query(
      value = "SELECT id FROM game_item WHERE id IN (:ids) ORDER BY id FOR KEY SHARE",
      nativeQuery = true)
  @QueryHints(@QueryHint(name = HibernateHints.HINT_NATIVE_SPACES, value = "game_item"))
  List<UUID> holdAgainstMerge(@Param("ids") Collection<UUID> ids);

  /**
   * Lists all UEX-owned identities for both-side name and slug ambiguity checks.
   *
   * @return every item carrying a UEX source id
   */
  List<GameItem> findByUexItemIdIsNotNull();

  /**
   * Lists every stored {@code external_uuid} with the row's UEX item id, for the item sync's
   * detection of UEX ids that moved to another item.
   *
   * @return one ref per {@code game_item} row with an {@code external_uuid}
   */
  @Query(
      "SELECT g.uexItemId AS uexItemId, g.externalUuid AS externalUuid FROM GameItem g"
          + " WHERE g.externalUuid IS NOT NULL")
  List<ExternalUuidRef> findExternalUuidRefs();

  /** A {@code game_item} row's {@code external_uuid} and, when it has one, its UEX item id. */
  interface ExternalUuidRef {

    /**
     * The row's UEX item id.
     *
     * @return the UEX item id, or {@code null} for a row not bound to UEX
     */
    @Nullable
    Integer getUexItemId();

    /**
     * The row's cross-source UUID.
     *
     * @return the external UUID; never {@code null}, the query filters on it
     */
    @NotNull
    UUID getExternalUuid();
  }

  /**
   * Finds game items by {@code class_name}, ignoring case; the column is not unique, so callers
   * treat more than one match as ambiguous.
   *
   * @param className the RSI engine class name to match ignoring case
   * @return every item whose {@code class_name} equals {@code className} ignoring case (possibly
   *     empty)
   */
  List<GameItem> findByClassNameIgnoreCase(String className);

  /**
   * Finds game items by {@code name}, ignoring case; the column is not unique, so callers treat
   * more than one match as ambiguous.
   *
   * @param name the display name to match ignoring case
   * @return every item whose {@code name} equals {@code name} ignoring case (possibly empty)
   */
  List<GameItem> findByNameIgnoreCase(String name);

  /**
   * Finds every live Wiki identity carrying an exact source name, including UEX-claimed variants.
   *
   * @param name the UEX display name to compare ignoring case and surrounding whitespace
   * @return all Wiki-side candidates, so callers can reject ambiguity before adoption
   */
  @Query(
      "SELECT g FROM GameItem g WHERE g.scwikiSyncedAt IS NOT NULL"
          + " AND g.scwikiDeletedAt IS NULL"
          + " AND LOWER(TRIM(COALESCE(g.scwikiName, g.name))) = LOWER(TRIM(:name))")
  List<GameItem> findWikiNameCandidates(@Param("name") String name);

  /**
   * Returns every distinct non-null {@code external_uuid}, the item set the Wiki item sync fetches
   * details for.
   *
   * @return all distinct non-null external UUIDs
   */
  @Query("SELECT DISTINCT g.externalUuid FROM GameItem g WHERE g.externalUuid IS NOT NULL")
  List<UUID> findAllExternalUuids();

  /**
   * Lists known Wiki identities whose omission from the player-relevant pool needs full-scope
   * proof.
   *
   * @return external UUIDs of every Wiki-written item, including tombstones
   */
  @Query(
      "SELECT g.externalUuid FROM GameItem g WHERE g.scwikiSyncedAt IS NOT NULL"
          + " AND g.externalUuid IS NOT NULL")
  List<UUID> findKnownWikiExternalUuids();

  /**
   * Restores known Wiki rows whose existence was verified without rewriting their metadata.
   *
   * @param uuids bounded non-empty set of positively verified game UUIDs
   * @param now time of the presence correction
   * @return the number of tombstones cleared
   */
  @Modifying(flushAutomatically = true)
  @Query(
      "UPDATE GameItem g SET g.scwikiDeletedAt = NULL, g.version = COALESCE(g.version, 0) + 1,"
          + " g.updatedAt = :now WHERE g.scwikiSyncedAt IS NOT NULL AND g.scwikiDeletedAt IS NOT"
          + " NULL AND g.externalUuid IN :uuids")
  int restoreKnownWikiItems(@Param("uuids") Collection<UUID> uuids, @Param("now") Instant now);

  /**
   * Loads every row without an {@code external_uuid} owned by the given source system, for the Wiki
   * backfill's name/slug reconciliation.
   *
   * @param sourceSystems the owning source system to filter on
   * @return the uuid-less rows owned solely by {@code sourceSystems}
   */
  List<GameItem> findByExternalUuidIsNullAndSourceSystems(GameItemSourceSystem sourceSystems);

  /**
   * Soft-deletes UEX ownership of every unmarked row whose {@code uex_item_id} is not in {@code
   * seenIds}. Callers must pass a non-empty seen set.
   *
   * @param seenIds UEX item ids successfully processed in the current run
   * @param now timestamp to stamp on the soft-deleted rows
   * @return number of rows marked deleted
   */
  @Modifying
  @Query(
      """
      UPDATE GameItem g SET g.uexDeletedAt = :now,
        g.version = COALESCE(g.version, 0) + 1, g.updatedAt = :now
      WHERE g.uexItemId IS NOT NULL
      AND g.uexItemId NOT IN :seenIds
      AND g.uexDeletedAt IS NULL
      """)
  int markUexDeletedExcept(
      @Param("seenIds") Collection<Integer> seenIds, @Param("now") Instant now);

  /**
   * Soft-deletes SC Wiki ownership of every unmarked Wiki-written row ({@code scwiki_synced_at IS
   * NOT NULL}) whose {@code external_uuid} is not in {@code seenExternalUuids}.
   *
   * <p>Callers must pass a non-empty seen set and only after every kind endpoint fetched
   * successfully.
   *
   * @param seenExternalUuids the external UUIDs the Wiki item backfill touched this run
   * @param now timestamp to stamp on the soft-deleted rows
   * @return number of rows marked deleted
   */
  @Modifying
  @Query(
      """
      UPDATE GameItem g SET g.scwikiDeletedAt = :now,
        g.version = COALESCE(g.version, 0) + 1, g.updatedAt = :now
      WHERE g.scwikiSyncedAt IS NOT NULL
      AND g.externalUuid NOT IN :seenExternalUuids
      AND g.scwikiDeletedAt IS NULL
      """)
  int markScwikiDeletedExcept(
      @Param("seenExternalUuids") Collection<UUID> seenExternalUuids, @Param("now") Instant now);

  /**
   * The UEX item id and local id of every game item. One query for the whole table; the UEX syncs
   * resolve every row of a run against the resulting map instead of looking the parent up per row
   * (BE-PERF-09).
   *
   * @return one (UEX id, local id) row per GameItem that carries a UEX id
   */
  @Query("SELECT e.uexItemId AS uexId, e.id AS id FROM GameItem e WHERE e.uexItemId IS NOT NULL")
  List<UexKeyRef> findUexItemRefs();

  /**
   * Projects the items matching any of the given keys, retired ones included, for the exchange's
   * catalogue resolution (REQ-XCH-012); every collection must be non-empty. Every key is read
   * through an index (REQ-DATA-017).
   *
   * @param ids item ids
   * @param classNames upper-cased class names
   * @param guids Wiki or game-file UUIDs
   * @param uexIds UEX item ids
   * @param names lower-cased display names
   * @param nameKeys lower-cased name keys
   * @return one row per matching item
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.api"
          + ".GameItemRepository$ExchangeItemKeyRow(gi.id, gi.name, gi.className,"
          + " gi.externalUuid, gi.p4kUuid, gi.uexItemId, gi.nameKey,"
          + RETIRED_ITEM
          + ") FROM GameItem gi"
          + " WHERE gi.id IN :ids OR UPPER(gi.className) IN :classNames"
          + " OR gi.externalUuid IN :guids OR gi.p4kUuid IN :guids OR gi.uexItemId IN :uexIds"
          + " OR LOWER(gi.name) IN :names OR LOWER(gi.nameKey) IN :nameKeys")
  List<ExchangeItemKeyRow> findExchangeKeyRows(
      @Param("ids") Collection<UUID> ids,
      @Param("classNames") Collection<String> classNames,
      @Param("guids") Collection<UUID> guids,
      @Param("uexIds") Collection<Integer> uexIds,
      @Param("names") Collection<String> names,
      @Param("nameKeys") Collection<String> nameKeys);

  /**
   * Lists the distinct game versions the UEX item sync stamped on the items, for the "P4K import
   * due" signal (REQ-OBS-022).
   *
   * @return the distinct non-null {@code uex_game_version_seen} values, in no particular order
   */
  @Query(
      "SELECT DISTINCT g.uexGameVersionSeen FROM GameItem g WHERE g.uexGameVersionSeen IS NOT NULL")
  List<String> findDistinctUexGameVersions();

  /**
   * The identifiers of one game item, for resolving an item reference (REQ-XCH-012).
   *
   * @param id the item's id
   * @param name the item's display name
   * @param className the item's DataForge class name, or {@code null}
   * @param externalUuid the item's Wiki UUID, or {@code null}
   * @param p4kUuid the item's game-file UUID, or {@code null}
   * @param uexId the item's UEX id, or {@code null}
   * @param nameKey the item's {@code global.ini} name key, or {@code null}
   * @param retired whether the P4K swept the item or a review case hid it (REQ-P4K-013)
   */
  record ExchangeItemKeyRow(
      UUID id,
      String name,
      String className,
      UUID externalUuid,
      UUID p4kUuid,
      Integer uexId,
      String nameKey,
      boolean retired) {}
}
