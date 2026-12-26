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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kUnreadKeys;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Watches the keys that name the records of the datasets and the keys their parts join by
 * (REQ-P4K-003). A row whose key cannot be read belongs to a record nobody can name, so its dataset
 * does not tell of every record any more: what is built from it is partial, and the run reports the
 * rows.
 */
final class P4kReducedRowKeys {

  /** The field of a record's row holding its GUID. */
  private static final String GUID = "guid";

  /** The field of a record's row holding its Record name. */
  private static final String CLASS_NAME = "className";

  /** The field of a component's row holding its owner's GUID. */
  private static final String OWNER_GUID = "ownerGuid";

  /** The field of a component's row holding its owner's record index. */
  private static final String OWNER_RECORD_INDEX = "ownerRecordIndex";

  /** The field of a component's row holding its place among the owner's components. */
  private static final String COMPONENT_ORDINAL = "componentOrdinal";

  /** The field of a record's row holding its record index. */
  private static final String RECORD_INDEX = "recordIndex";

  /** RSI's ship id. */
  private static final Key RSI_ID = new Key(P4kReducedPledges.RSI_ID, P4kReducedPledges::rsiId);

  /** The GUID a record is named by. */
  private static final Key GUID_KEY = Key.guid(GUID);

  /** The Record name a record is named by. */
  private static final Key CLASS_KEY = Key.text(CLASS_NAME);

  /** The Record name of a record that is named by its GUID, which is stored and shown. */
  private static final Key SHOWN_CLASS_KEY = optional(CLASS_KEY);

  /** The GUID a component names its owner by. */
  private static final Key OWNER_KEY = Key.guid(OWNER_GUID);

  /** The place of a ship's record, which its cargo grids name it by. */
  private static final Key SHIP_INDEX_KEY = Key.whole("shipRecordIndex");

  /**
   * The number of a record in the datasets whose records are named by a GUID and joined by that
   * number; one that several records state names none of them.
   */
  private static final Map<String, Key> RECORD_NUMBERS =
      Map.of(
          P4kReducedBlueprints.BLUEPRINTS,
          Key.whole(RECORD_INDEX),
          P4kReducedContracts.CONTRACTS,
          new Key("source", row -> P4kReducedContracts.sourceKey(row.get("source")).value()));

  /**
   * The number of a record in the datasets whose records are named by a GUID alone; a number that
   * cannot be read or that several records state leaves open what is joined by it, and no record.
   */
  private static final Map<String, Key> JOIN_NUMBERS =
      Map.of(P4kReducedShips.BASE_FACTS, SHIP_INDEX_KEY);

  /** The keys of each watched dataset. */
  private static final Map<String, Keys> WATCHED = watched();

  private final P4kUnreadKeys unread = new P4kUnreadKeys();
  private final P4kUnreadKeys unjoined = new P4kUnreadKeys();
  private final Map<String, Map<Object, Integer>> stated = new HashMap<>();

  /**
   * One key of a row.
   *
   * @param field the field
   * @param reader reads the key off the row, {@code null} for one that cannot be read
   */
  private record Key(@NotNull String field, @NotNull Function<JsonNode, @Nullable Object> reader) {

    /**
     * A key that is a text.
     *
     * @param field the field
     * @return the key
     */
    @NotNull
    private static Key text(@NotNull String field) {
      return new Key(field, row -> P4kReducedCells.text(row.get(field)));
    }

    /**
     * A key that is a GUID.
     *
     * @param field the field
     * @return the key
     */
    @NotNull
    private static Key guid(@NotNull String field) {
      return new Key(field, row -> P4kReducedCells.guid(row.get(field)));
    }

    /**
     * A key that is a whole number.
     *
     * @param field the field
     * @return the key
     */
    @NotNull
    private static Key whole(@NotNull String field) {
      return new Key(field, row -> P4kReducedCells.whole(row.get(field)));
    }
  }

  /**
   * A key a row may leave out or lack, but not state in a form nobody can read.
   *
   * @param key the key
   * @return the key, read as something else than {@code null} when the row states none
   */
  @NotNull
  private static Key optional(@NotNull Key key) {
    return new Key(
        key.field(),
        row ->
            P4kReducedCells.gap(row.get(key.field())) == P4kGap.UNREADABLE
                ? key.reader().apply(row)
                : key);
  }

  /**
   * The objects the entries of a list of an inventory row belong to.
   *
   * @param list the list
   * @return the key, {@code null} when an entry does not tell
   */
  @NotNull
  private static Key storageObjects(@NotNull String list) {
    return new Key(list, row -> P4kReducedStorage.namesEveryObject(row, list) ? row : null);
  }

  /**
   * The marker of a key of a plain row.
   *
   * @param field the key's field
   * @return the key, {@code null} for a marker that cannot be read
   */
  @NotNull
  private static Key marker(@NotNull String field) {
    return new Key(
        P4kReducedCells.FIELD_ORIGINS,
        row -> P4kReducedCells.isFieldOriginUnreadable(row, "/" + field) ? null : row);
  }

  /**
   * The keys every row of some datasets needs.
   *
   * @param kind the kind the datasets belong to
   * @param paths the dataset paths
   * @param keys the keys
   */
  private record Keys(@NotNull P4kKind kind, @NotNull Set<String> paths, @NotNull List<Key> keys) {

    @NotNull
    private static Keys of(
        @NotNull P4kKind kind, @NotNull Set<String> paths, @NotNull Key... keys) {
      return new Keys(kind, paths, List.of(keys));
    }
  }

  /**
   * Checks the keys of one row.
   *
   * @param path the dataset path
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    Keys watched = WATCHED.get(path);
    if (watched == null) {
      return;
    }
    boolean noRow = P4kReducedCells.isNoObject(row);
    for (Key key : watched.keys()) {
      if (noRow || key.reader().apply(row) == null) {
        unread.add(watched.kind(), path, key.field());
      }
    }
    Key number = RECORD_NUMBERS.get(path);
    if (number != null && !noRow) {
      countRepeated(unread, watched.kind(), path, number, row);
    }
    Key join = JOIN_NUMBERS.get(path);
    if (join != null && !noRow) {
      if (optional(join).reader().apply(row) == null) {
        unjoined.add(watched.kind(), path, join.field());
      }
      countRepeated(unjoined, watched.kind(), path, join, row);
    }
  }

  /** Counts every record of a number that several records state. */
  private void countRepeated(
      @NotNull P4kUnreadKeys counts,
      @NotNull P4kKind kind,
      @NotNull String path,
      @NotNull Key key,
      @NotNull JsonNode row) {
    Object number = key.reader().apply(row);
    if (number == null) {
      return;
    }
    int rows = stated.computeIfAbsent(path, _ -> new HashMap<>()).merge(number, 1, Integer::sum);
    if (rows == 2) {
      counts.add(kind, path, key.field());
    }
    if (rows > 1) {
      counts.add(kind, path, key.field());
    }
  }

  /**
   * Adds what the rows without a key take away to the catalogue's head.
   *
   * @param head the head as the file states it
   * @return the head with the rows, and everything built from their datasets partial but for a
   *     number records are only joined by
   */
  @NotNull
  P4kCatalogueHead narrow(@NotNull P4kCatalogueHead head) {
    return unread.isEmpty() && unjoined.isEmpty()
        ? head
        : head.withUnreadKeys(
            P4kReducedCompleteness.without(head.completeness(), unread.datasets()),
            Stream.concat(unread.counted().stream(), unjoined.counted().stream()).toList());
  }

  /**
   * Lists the watched datasets with their keys.
   *
   * @return the keys by dataset path
   */
  @NotNull
  private static Map<String, Keys> watched() {
    Map<String, Keys> byPath = new HashMap<>();
    Stream.of(equipment(), materials(), places(), rewards(), pledges())
        .flatMap(List::stream)
        .forEach(keys -> keys.paths().forEach(path -> byPath.put(path, keys)));
    return Map.copyOf(byPath);
  }

  /** The keys of the datasets of the manufacturers, items and ships. */
  @NotNull
  private static List<Keys> equipment() {
    return List.of(
        Keys.of(
            P4kKind.MANUFACTURER,
            Set.of(P4kReducedListings.MANUFACTURERS),
            GUID_KEY,
            SHOWN_CLASS_KEY),
        Keys.of(
            P4kKind.ITEM,
            Set.of(P4kReducedItems.ITEMS),
            GUID_KEY,
            Key.whole(RECORD_INDEX),
            SHOWN_CLASS_KEY),
        Keys.of(P4kKind.ITEM, Set.of(P4kReducedItems.DEFINITIONS), GUID_KEY),
        Keys.of(P4kKind.ITEM, P4kReducedItemStats.OWNED, OWNER_KEY),
        Keys.of(P4kKind.ITEM, P4kReducedLoadoutValues.PATHS, OWNER_KEY),
        Keys.of(
            P4kKind.ITEM,
            Set.of(P4kReducedFuelTanks.CONTAINERS, P4kReducedMiningLasers.LASERS),
            OWNER_KEY),
        Keys.of(
            P4kKind.ITEM,
            Set.of(P4kReducedItemStats.Paths.AMMO_DEFINITIONS),
            Key.whole(RECORD_INDEX)),
        Keys.of(
            P4kKind.ITEM,
            Set.of(P4kReducedItemStats.Paths.RESISTANCE_MACROS),
            new Key("source.guid", P4kReducedItemStats::macroGuid)),
        Keys.of(
            P4kKind.ITEM,
            Set.of(P4kReducedItemPorts.PORTS),
            OWNER_KEY,
            Key.whole(OWNER_RECORD_INDEX)),
        Keys.of(
            P4kKind.ITEM,
            Set.of(P4kReducedCargoGrids.FACILITIES),
            OWNER_KEY,
            Key.whole(COMPONENT_ORDINAL)),
        Keys.of(P4kKind.SHIP, Set.of(P4kReducedShips.SHIPS), GUID_KEY, SHOWN_CLASS_KEY),
        Keys.of(P4kKind.SHIP, Set.of(P4kReducedShips.BASE_FACTS), Key.guid("shipGuid")),
        Keys.of(P4kKind.SHIP, Set.of(P4kReducedCargoGrids.MOUNTS), SHIP_INDEX_KEY),
        Keys.of(P4kKind.SHIP, Set.of(P4kReducedPowerPools.NETWORKS), OWNER_KEY),
        Keys.of(
            P4kKind.ITEM,
            Set.of(P4kReducedListings.PAINTS),
            Key.guid(P4kReducedListings.PAINT_ITEM),
            marker(P4kReducedListings.PAINT_ITEM)));
  }

  /** The keys of the datasets of the materials, the blueprints and the cargo loading. */
  @NotNull
  private static List<Keys> materials() {
    return List.of(
        Keys.of(
            P4kKind.COMMODITY, Set.of(P4kReducedResources.COMMODITIES), GUID_KEY, SHOWN_CLASS_KEY),
        Keys.of(
            P4kKind.COMMODITY, Set.of(P4kReducedResources.PRESENTATION), Key.guid("commodityGuid")),
        Keys.of(
            P4kKind.RESOURCE_GROUP,
            Set.of(P4kReducedResources.GROUPS, P4kReducedResources.PARENTS),
            GUID_KEY,
            SHOWN_CLASS_KEY),
        Keys.of(
            P4kKind.BLUEPRINT,
            Set.of(P4kReducedBlueprints.BLUEPRINTS),
            GUID_KEY,
            Key.whole(RECORD_INDEX),
            SHOWN_CLASS_KEY),
        Keys.of(
            P4kKind.BLUEPRINT,
            Set.of(P4kReducedBlueprints.TIERS, P4kReducedBlueprints.PRESENTATION),
            new Key("blueprint.recordIndex", P4kReducedBlueprints::blueprintIndex)),
        Keys.of(P4kKind.BLUEPRINT, Set.of(P4kReducedBlueprints.PROPERTIES), GUID_KEY, CLASS_KEY),
        Keys.of(P4kKind.BLUEPRINT, Set.of(P4kReducedBlueprints.PROCESSES), GUID_KEY),
        Keys.of(
            P4kKind.BLUEPRINT_CATEGORY,
            Set.of(P4kReducedBlueprints.CATEGORIES),
            GUID_KEY,
            SHOWN_CLASS_KEY),
        Keys.of(
            P4kKind.CARGO_LOADING_RULE, P4kReducedCargoLoading.PATHS, GUID_KEY, SHOWN_CLASS_KEY),
        Keys.of(P4kKind.RESOURCE_TYPE, Set.of(P4kReducedResources.TYPES), GUID_KEY, CLASS_KEY));
  }

  /** The keys of the datasets of the starmap and the shops. */
  @NotNull
  private static List<Keys> places() {
    return List.of(
        Keys.of(
            P4kKind.STARMAP_OBJECT,
            Set.of(P4kReducedStarmap.OBJECTS),
            GUID_KEY,
            SHOWN_CLASS_KEY,
            optional(Key.text("recordPath"))),
        Keys.of(
            P4kKind.STARMAP_OBJECT,
            Set.of(
                P4kReducedStarmap.TYPES,
                P4kReducedStarmapAmenities.AMENITIES,
                P4kReducedJurisdictions.JURISDICTIONS),
            GUID_KEY),
        Keys.of(
            P4kKind.STARMAP_OBJECT, Set.of(P4kReducedStarmap.PLACEMENTS), Key.guid("objectGuid")),
        Keys.of(
            P4kKind.STARMAP_OBJECT,
            Set.of(P4kReducedJumpPoints.ENDPOINTS),
            Key.guid("starmapRecordGuid")),
        Keys.of(
            P4kKind.STARMAP_OBJECT,
            Set.of(P4kReducedStorage.INVENTORIES),
            storageObjects(P4kReducedStorage.LOCATIONS),
            storageObjects(P4kReducedStorage.REDIRECTS)),
        Keys.of(
            P4kKind.STARMAP_OBJECT,
            Set.of(P4kReducedJumpPoints.CONFIGURATIONS),
            OWNER_KEY,
            Key.whole(OWNER_RECORD_INDEX),
            Key.whole(COMPONENT_ORDINAL)),
        Keys.of(P4kKind.SHOP, Set.of(P4kReducedListings.SHOPS), Key.text("key")));
  }

  /** The keys of the datasets of the contracts, the blueprint pools and the reputation. */
  @NotNull
  private static List<Keys> rewards() {
    return List.of(
        Keys.of(
            P4kKind.BLUEPRINT_POOL, Set.of(P4kReducedBlueprintPools.POOLS), GUID_KEY, CLASS_KEY),
        Keys.of(
            P4kKind.BLUEPRINT_POOL,
            Set.of(P4kReducedBlueprintPools.WEIGHTS, P4kReducedBlueprintPools.SOURCES),
            new Key("pool.guid", P4kReducedBlueprintPools::poolGuid)),
        Keys.of(
            P4kKind.CONTRACT,
            Set.of(P4kReducedContracts.CONTRACTS),
            new Key(GUID, P4kReducedContracts::rowGuid),
            Key.text("debugName"),
            marker("debugName")),
        Keys.of(
            P4kKind.CONTRACT,
            Set.of(P4kReducedContracts.MISSION_TITLES),
            new Key("contract", row -> P4kReducedContracts.sourceKey(row.get("contract")).value())),
        Keys.of(P4kKind.CONTRACT_SCENARIO, P4kReducedContractScenarios.PATHS, GUID_KEY, CLASS_KEY),
        Keys.of(P4kKind.GAME_FACTION, Set.of(P4kReducedGameFactions.FACTIONS), GUID_KEY, CLASS_KEY),
        Keys.of(
            P4kKind.REPUTATION_STANDING,
            Set.of(P4kReducedReputation.STANDINGS),
            GUID_KEY,
            CLASS_KEY),
        Keys.of(P4kKind.REPUTATION_SCOPE, Set.of(P4kReducedReputation.SCOPES), GUID_KEY, CLASS_KEY),
        Keys.of(
            P4kKind.REPUTATION_CONTEXT, Set.of(P4kReducedReputation.CONTEXTS), GUID_KEY, CLASS_KEY),
        Keys.of(
            P4kKind.FACTION_REPUTATION, Set.of(P4kReducedReputation.FACTIONS), GUID_KEY, CLASS_KEY),
        Keys.of(
            P4kKind.REPUTATION_PERK_LIST,
            Set.of(P4kReducedPerkLists.PERK_LISTS),
            GUID_KEY,
            CLASS_KEY));
  }

  /** The keys of the datasets of the RSI store. */
  @NotNull
  private static List<Keys> pledges() {
    return List.of(
        Keys.of(P4kKind.SHIP_PLEDGE, Set.of(P4kReducedPledges.ROWS), RSI_ID),
        Keys.of(
            P4kKind.SHIP_PLEDGE,
            Set.of(P4kReducedPledges.SNAPSHOT),
            optional(Key.text("source")),
            optional(Key.text("sourceRevision")),
            optional(Key.text("captureDate")),
            optional(Key.text("reviewedDate")),
            optional(Key.whole("revision")),
            optional(Key.text("scope"))),
        Keys.of(
            P4kKind.SHIP_PLEDGE,
            Set.of(P4kReducedListings.STORE_SLUGS),
            optional(RSI_ID),
            optional(Key.guid(P4kReducedListings.SHIP_GUID)),
            optional(
                new Key(
                    P4kReducedListings.RETIRED,
                    row -> P4kReducedCells.bool(row.get(P4kReducedListings.RETIRED))))));
  }
}
