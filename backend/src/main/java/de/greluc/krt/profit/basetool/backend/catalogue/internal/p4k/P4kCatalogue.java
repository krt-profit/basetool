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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The parts of a catalogue the import holds in memory: the head, the five base kinds, the starmap
 * objects, the shops, the curated ship store slugs and pledges, the paints, the resource groups,
 * the resource types, the cargo loading records, the blueprint categories, the blueprint pools, the
 * crafting records the blueprints refer to, the reputation records, the contract records and the
 * texts by key. The loadouts are streamed in a pass of their own ({@link
 * P4kCatalogueFormatReader#readLoadouts}); every other kind of the file is skipped while reading.
 *
 * @param head the head
 * @param manufacturers the manufacturers, empty when the file has none
 * @param items the items, empty when the file has none
 * @param ships the ships, empty when the file has none
 * @param commodities the commodities, empty when the file has none
 * @param blueprints the blueprints, empty when the file has none
 * @param starmapObjects the starmap objects, empty when the file has none
 * @param shops the shops, empty when the file has none
 * @param shipStoreSlugs the curated ship store slugs, empty when the file has none
 * @param shipStorePledges the curated ships players cannot fly yet, {@link
 *     P4kShipStorePledges#ABSENT} when the file holds none
 * @param paints the paints, empty when the file has none
 * @param resourceGroups the resource groups, empty when the file has none
 * @param resourceTypes the resource types, empty when the file has none
 * @param cargoLoadingRules the global cargo loading records, empty when the file has none
 * @param blueprintCategories the blueprint categories, empty when the file has none
 * @param blueprintPools the blueprint pools, empty when the file has none
 * @param crafting the gameplay properties, dismantle processes and crafting globals
 * @param reputation the reputation records
 * @param contracts the contract records
 * @param gameTexts the texts by localisation key, for values that name their text by key
 */
public record P4kCatalogue(
    @NotNull P4kCatalogueHead head,
    @NotNull @Unmodifiable List<P4kManufacturerDto> manufacturers,
    @NotNull @Unmodifiable List<P4kItemDto> items,
    @NotNull @Unmodifiable List<P4kShipDto> ships,
    @NotNull @Unmodifiable List<P4kCommodityDto> commodities,
    @NotNull @Unmodifiable List<P4kBlueprintDto> blueprints,
    @NotNull @Unmodifiable List<P4kStarmapObjectDto> starmapObjects,
    @NotNull @Unmodifiable List<P4kShopDto> shops,
    @NotNull @Unmodifiable List<P4kShipStoreSlug> shipStoreSlugs,
    @NotNull P4kShipStorePledges shipStorePledges,
    @NotNull @Unmodifiable List<P4kPaintDto> paints,
    @NotNull @Unmodifiable List<P4kResourceGroupDto> resourceGroups,
    @NotNull @Unmodifiable List<P4kResourceTypeDto> resourceTypes,
    @NotNull @Unmodifiable List<P4kCargoLoadingRuleDto> cargoLoadingRules,
    @NotNull @Unmodifiable List<P4kBlueprintCategoryDto> blueprintCategories,
    @NotNull @Unmodifiable List<P4kBlueprintPoolDto> blueprintPools,
    @NotNull P4kCraftingReferences crafting,
    @NotNull P4kReputationCatalogue reputation,
    @NotNull P4kContractCatalogue contracts,
    @NotNull P4kGameTexts gameTexts) {

  /** The top-level field holding the paints, also its completeness key. */
  public static final String PAINTS = "paints";

  /** The top-level field holding the loadouts, also its completeness key. */
  public static final String LOADOUTS = "loadouts";

  /**
   * The completeness key of the items' default mounts ({@link P4kItemDto#defaultMounts()}):
   * complete when the counts cover every vehicle loadout, so a listed item's counts are its whole
   * evidence (REQ-P4K-084). Only the reduced catalogue states it.
   */
  public static final String DEFAULT_MOUNTS = "defaultMounts";

  /**
   * The completeness key of the items' fuel tank capacities ({@link P4kItemDto#fuelCapacityScu()}):
   * complete when the catalogue lists the resource containers of every fuel tank, so an item
   * without a capacity holds none (REQ-P4K-100). Only the reduced catalogue of p4kx 0.5.3 and later
   * states it.
   */
  public static final String FUEL_TANKS = "fuelTanks";

  /**
   * The completeness key of the items' mining laser values ({@link P4kItemDto#miningLaser()}):
   * complete when the catalogue lists the mining laser component of every item, so an item without
   * one is no mining laser (REQ-P4K-105). Only the reduced catalogue of p4kx 0.5.3 and later states
   * it.
   */
  public static final String MINING_LASERS = "miningLasers";

  /**
   * The completeness key of the items' vehicle armour facts: complete when the catalogue lists the
   * vehicle armour component of every item, so a stored vehicle armour fact the catalogue no longer
   * carries is removed (REQ-P4K-111). The items' own completeness does not depend on it.
   */
  public static final String VEHICLE_ARMOR = "vehicleArmor";

  /**
   * The completeness key of the item loadouts: complete when the loadouts list the roots of every
   * item, not only those of ships and vehicles, so an item without a loadout has no ports
   * (REQ-P4K-101). Only the reduced catalogue of p4kx 0.5.3 and later states it.
   */
  public static final String ITEM_LOADOUTS = "itemLoadouts";

  /**
   * The completeness key of the items' port definitions ({@link P4kItemDto#ports()}): complete when
   * the catalogue lists the port containers of every item, so an item without one declares no port
   * (REQ-P4K-112).
   */
  public static final String ITEM_PORTS = "itemPorts";

  /**
   * The completeness key of the ships' container sizes ({@link P4kShipDto#cargoContainerScu()}):
   * complete when the catalogue lists every cargo grid, every facility mount and every item
   * definition, so a ship's sizes are every size its grids take (REQ-P4K-104).
   */
  public static final String CARGO_CONTAINERS = "cargoContainers";

  /**
   * The completeness key of the items' cargo grids ({@link P4kItemLoadoutValues#cargoGrid()}):
   * complete when the catalogue lists every facility and every item definition, whose cargo items
   * give the container sizes (REQ-P4K-119).
   */
  public static final String CARGO_GRIDS = "cargoGrids";

  /**
   * The completeness key of the missiles' explosions ({@link P4kItemLoadoutValues#missile()}):
   * complete when the catalogue lists the explosive of every missile (REQ-P4K-119).
   */
  public static final String MISSILES = "missiles";

  /**
   * The completeness key of the power and coolant the items generate ({@link
   * P4kItemLoadoutValues#resourceOutput()}): complete when the catalogue lists every resource
   * component (REQ-P4K-119).
   */
  public static final String RESOURCE_OUTPUT = "resourceOutput";

  /**
   * The completeness key of the items' signatures ({@link P4kItemLoadoutValues#signature()}):
   * complete when the catalogue lists every resource component (REQ-P4K-119).
   */
  public static final String SIGNATURES = "signatures";

  /**
   * The completeness key of the speed and rotation limits ({@link P4kItemLoadoutValues#flight()}):
   * complete when the catalogue lists every flight control component (REQ-P4K-119).
   */
  public static final String FLIGHT_CONTROLLERS = "flightControllers";

  /**
   * The completeness key of the turrets the pilot can fire ({@link
   * P4kItemLoadoutValues#pilotControl()}): complete when the catalogue lists every turret component
   * (REQ-P4K-119).
   */
  public static final String PILOT_CONTROL = "pilotControl";

  /**
   * The completeness key of the resources items draw without a stated amount ({@link
   * P4kItemLoadoutValues#unstatedDraw()}): complete when the catalogue lists every resource
   * component (REQ-P4K-119).
   */
  public static final String UNSTATED_DRAW = "unstatedDraw";

  /** The key of the factory parts of player ships that are no item (REQ-P4K-123). */
  public static final String FACTORY_PARTS = "factoryParts";

  /**
   * The completeness key of the starmap objects' storage registrations (REQ-P4K-083), which only
   * the reduced catalogue states.
   */
  public static final String STORAGE_REGISTRATIONS = "storageRegistrations";

  /**
   * The completeness key of the faction reputations' earned scopes ({@link
   * P4kFactionReputationDto#earnedScopeGuids()}): complete when the contracts are, so a faction's
   * scopes are every scope a released contract grants its reputation in (REQ-P4K-089).
   */
  public static final String EARNED_SCOPES = "earnedScopes";

  /**
   * Copies every list.
   *
   * @param head the head
   * @param manufacturers the manufacturers
   * @param items the items
   * @param ships the ships
   * @param commodities the commodities
   * @param blueprints the blueprints
   * @param starmapObjects the starmap objects
   * @param shops the shops
   * @param shipStoreSlugs the ship store slugs
   * @param shipStorePledges the curated ships players cannot fly yet
   * @param paints the paints
   * @param resourceGroups the resource groups
   * @param resourceTypes the resource types
   * @param cargoLoadingRules the global cargo loading records
   * @param blueprintCategories the blueprint categories
   * @param blueprintPools the blueprint pools
   * @param crafting the crafting records
   * @param reputation the reputation records
   */
  public P4kCatalogue {
    manufacturers = List.copyOf(manufacturers);
    items = List.copyOf(items);
    ships = List.copyOf(ships);
    commodities = List.copyOf(commodities);
    blueprints = List.copyOf(blueprints);
    starmapObjects = List.copyOf(starmapObjects);
    shops = List.copyOf(shops);
    shipStoreSlugs = List.copyOf(shipStoreSlugs);
    paints = List.copyOf(paints);
    resourceGroups = List.copyOf(resourceGroups);
    resourceTypes = List.copyOf(resourceTypes);
    cargoLoadingRules = List.copyOf(cargoLoadingRules);
    blueprintCategories = List.copyOf(blueprintCategories);
    blueprintPools = List.copyOf(blueprintPools);
  }

  /**
   * Returns the records of one kind.
   *
   * @param kind the kind
   * @return its records, empty when the file has none
   */
  @NotNull
  @Unmodifiable
  public List<? extends P4kRecord> records(@NotNull P4kKind kind) {
    return switch (kind) {
      case MANUFACTURER -> manufacturers;
      case ITEM -> items;
      case SHIP -> ships;
      case COMMODITY -> commodities;
      case BLUEPRINT -> blueprints;
      case STARMAP_OBJECT -> starmapObjects;
      case SHOP -> shops;
      case RESOURCE_GROUP -> resourceGroups;
      case BLUEPRINT_CATEGORY -> blueprintCategories;
      case SHIP_PLEDGE -> shipStorePledges.rows();
      case REPUTATION_STANDING -> reputation.standings();
      case REPUTATION_SCOPE -> reputation.scopes();
      case REPUTATION_CONTEXT -> reputation.contexts();
      case FACTION_REPUTATION -> reputation.factionReputations();
      case REPUTATION_PERK_LIST -> reputation.perkLists();
      case GAME_FACTION -> reputation.gameFactions();
      case BLUEPRINT_POOL -> blueprintPools;
      case CONTRACT -> contracts.contracts();
      case CONTRACT_SCENARIO -> contracts.scenarios();
      case RESOURCE_TYPE -> resourceTypes;
      case CARGO_LOADING_RULE -> cargoLoadingRules;
    };
  }

  /** Changes the records of one kind. */
  @FunctionalInterface
  private interface RecordChange {

    /**
     * Returns the records to list instead.
     *
     * @param records the listed records
     * @return the records, each of the class of the list
     */
    @NotNull
    List<? extends P4kRecord> changed(@NotNull List<? extends P4kRecord> records);
  }

  /**
   * Returns a copy whose records of one kind went through a function; every other part stays.
   *
   * @param kind the kind, not {@link P4kKind#SHIP_PLEDGE}
   * @param mapper returns a record of the class it was given, the record itself when it keeps it
   * @return the copy
   * @throws IllegalArgumentException when the kind is {@link P4kKind#SHIP_PLEDGE}, whose entries
   *     are no records of their own
   * @throws ClassCastException when the mapper returns a record of another class
   */
  @NotNull
  public P4kCatalogue mapRecords(@NotNull P4kKind kind, @NotNull UnaryOperator<P4kRecord> mapper) {
    if (kind == P4kKind.SHIP_PLEDGE) {
      throw new IllegalArgumentException("The pledge dataset is no list of records.");
    }
    return replaced(head, kind, records -> records.stream().map(mapper).toList());
  }

  /**
   * Returns a copy that lists each GUID of a kind once, with its first record, and whose head
   * counts the others (REQ-P4K-082). A record without a readable GUID stays.
   *
   * @return the copy, or this catalogue when it repeats no GUID
   */
  @NotNull
  public P4kCatalogue firstRecords() {
    Map<P4kKind, Integer> repeated = new EnumMap<>(P4kKind.class);
    P4kCatalogue first = this;
    for (P4kKind kind : P4kKind.values()) {
      int repeats = kind == P4kKind.SHIP_PLEDGE ? 0 : repeats(records(kind));
      if (repeats > 0) {
        repeated.put(kind, repeats);
        first =
            first.replaced(head.withRepeatedRecords(repeated), kind, P4kCatalogue::firstOfEachGuid);
      }
    }
    return first;
  }

  private static int repeats(@NotNull List<? extends P4kRecord> records) {
    return records.size() - firstOfEachGuid(records).size();
  }

  @NotNull
  private static List<? extends P4kRecord> firstOfEachGuid(
      @NotNull List<? extends P4kRecord> records) {
    Set<UUID> seen = new HashSet<>();
    return records.stream()
        .filter(record -> {
          UUID guid = record.parsedGuid();
          return guid == null || seen.add(guid);
        })
        .toList();
  }

  /**
   * Returns a copy with another head and other records of one kind; every other part stays.
   *
   * @param head the head
   * @param kind the kind
   * @param change returns the records to list instead, each of the class of the list
   * @return the copy
   */
  @NotNull
  private P4kCatalogue replaced(
      @NotNull P4kCatalogueHead head, @NotNull P4kKind kind, @NotNull RecordChange change) {
    return new P4kCatalogue(
        head,
        mapped(kind, P4kKind.MANUFACTURER, manufacturers, P4kManufacturerDto.class, change),
        mapped(kind, P4kKind.ITEM, items, P4kItemDto.class, change),
        mapped(kind, P4kKind.SHIP, ships, P4kShipDto.class, change),
        mapped(kind, P4kKind.COMMODITY, commodities, P4kCommodityDto.class, change),
        mapped(kind, P4kKind.BLUEPRINT, blueprints, P4kBlueprintDto.class, change),
        mapped(kind, P4kKind.STARMAP_OBJECT, starmapObjects, P4kStarmapObjectDto.class, change),
        mapped(kind, P4kKind.SHOP, shops, P4kShopDto.class, change),
        shipStoreSlugs,
        shipStorePledges,
        paints,
        mapped(kind, P4kKind.RESOURCE_GROUP, resourceGroups, P4kResourceGroupDto.class, change),
        mapped(kind, P4kKind.RESOURCE_TYPE, resourceTypes, P4kResourceTypeDto.class, change),
        mapped(
            kind,
            P4kKind.CARGO_LOADING_RULE,
            cargoLoadingRules,
            P4kCargoLoadingRuleDto.class,
            change),
        mapped(
            kind,
            P4kKind.BLUEPRINT_CATEGORY,
            blueprintCategories,
            P4kBlueprintCategoryDto.class,
            change),
        mapped(kind, P4kKind.BLUEPRINT_POOL, blueprintPools, P4kBlueprintPoolDto.class, change),
        crafting,
        new P4kReputationCatalogue(
            mapped(
                kind,
                P4kKind.REPUTATION_STANDING,
                reputation.standings(),
                P4kReputationStandingDto.class,
                change),
            mapped(
                kind,
                P4kKind.REPUTATION_SCOPE,
                reputation.scopes(),
                P4kReputationScopeDto.class,
                change),
            mapped(
                kind,
                P4kKind.REPUTATION_CONTEXT,
                reputation.contexts(),
                P4kReputationContextDto.class,
                change),
            mapped(
                kind,
                P4kKind.REPUTATION_PERK_LIST,
                reputation.perkLists(),
                P4kReputationPerkListDto.class,
                change),
            mapped(
                kind,
                P4kKind.FACTION_REPUTATION,
                reputation.factionReputations(),
                P4kFactionReputationDto.class,
                change),
            mapped(
                kind,
                P4kKind.GAME_FACTION,
                reputation.gameFactions(),
                P4kGameFactionDto.class,
                change)),
        new P4kContractCatalogue(
            mapped(kind, P4kKind.CONTRACT, contracts.contracts(), P4kContractDto.class, change),
            mapped(
                kind,
                P4kKind.CONTRACT_SCENARIO,
                contracts.scenarios(),
                P4kContractScenarioDto.class,
                change)),
        gameTexts);
  }

  /**
   * Changes the records of a list when it holds the kind being changed.
   *
   * @param kind the kind being changed
   * @param listKind the kind the list holds
   * @param records the list
   * @param type the class of its records
   * @param change returns the records to list instead
   * @param <T> the record type
   * @return the changed list, or the list itself when it holds another kind
   */
  @NotNull
  @Unmodifiable
  private static <T extends P4kRecord> List<T> mapped(
      @NotNull P4kKind kind,
      @NotNull P4kKind listKind,
      @NotNull @Unmodifiable List<T> records,
      @NotNull Class<T> type,
      @NotNull RecordChange change) {
    if (kind != listKind) {
      return records;
    }
    List<T> changed = new ArrayList<>(records.size());
    for (P4kRecord record : change.changed(records)) {
      changed.add(type.cast(record));
    }
    return List.copyOf(changed);
  }
}
