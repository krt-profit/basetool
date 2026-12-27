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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Routes the rows of the held datasets to the part that reads them and assembles the catalogue once
 * every dataset is read, so the order of the datasets in the file does not matter.
 */
final class P4kReducedParts {

  /** The public names, the texts of names. */
  static final String PUBLIC_NAMES = "texts.publicNames";

  /** The game texts, the texts of descriptions and other prose. */
  static final String GAME_TEXTS = "texts.gameTexts";

  /** Every dataset a read holds in memory. */
  private static final Set<String> HELD = held();

  /** The datasets read in part, with the union of the fields every part keeps of a row. */
  private static final Map<String, Set<String>> KEPT_FIELDS = keptFieldsByPath();

  private final P4kReducedRowKeys rowKeys = new P4kReducedRowKeys();
  private final P4kReducedTexts texts = new P4kReducedTexts();
  private final P4kReducedItems items = new P4kReducedItems();
  private final P4kReducedItemStats stats = new P4kReducedItemStats();
  private final P4kReducedFuelTanks fuelTanks = new P4kReducedFuelTanks();
  private final P4kReducedMiningLasers miningLasers = new P4kReducedMiningLasers();
  private final P4kReducedItemPorts itemPorts = new P4kReducedItemPorts();
  private final P4kReducedLoadoutValues loadoutValues = new P4kReducedLoadoutValues();
  private final P4kReducedPowerPools powerPools = new P4kReducedPowerPools();
  private final P4kReducedCargoGrids cargoGrids = new P4kReducedCargoGrids();
  private final P4kReducedShips ships = new P4kReducedShips();
  private final P4kReducedResources resources = new P4kReducedResources();
  private final P4kReducedCargoLoading cargoLoading = new P4kReducedCargoLoading();
  private final P4kReducedStarmap starmap = new P4kReducedStarmap();
  private final P4kReducedJumpPoints jumpPoints = new P4kReducedJumpPoints();
  private final P4kReducedStarmapAmenities starmapAmenities = new P4kReducedStarmapAmenities();
  private final P4kReducedJurisdictions jurisdictions = new P4kReducedJurisdictions();
  private final P4kReducedStorage storage = new P4kReducedStorage();
  private final P4kReducedBlueprints blueprints = new P4kReducedBlueprints();
  private final P4kReducedListings listings = new P4kReducedListings();
  private final P4kReducedPledges pledges = new P4kReducedPledges();
  private final P4kReducedReputation reputation = new P4kReducedReputation();
  private final P4kReducedPerkLists perkLists = new P4kReducedPerkLists();
  private final P4kReducedGameFactions gameFactions = new P4kReducedGameFactions();
  private final P4kReducedBlueprintPools blueprintPools = new P4kReducedBlueprintPools();
  private final P4kReducedContracts contracts = new P4kReducedContracts();
  private final P4kReducedContractScenarios scenarios = new P4kReducedContractScenarios();

  /**
   * Whether a read holds the rows of a dataset.
   *
   * @param path the dataset path, e.g. {@code definitions.items}
   * @return {@code true} for a dataset a part reads
   */
  static boolean isHeld(@NotNull String path) {
    return HELD.contains(path);
  }

  /**
   * Returns the fields a part keeps of each row of a dataset it reads in part; only those fields
   * are read into memory and counted against the held budget.
   *
   * @param path the dataset path
   * @return the kept fields, or {@code null} for a dataset no part reads in part
   */
  @Nullable
  static Set<String> keptFields(@NotNull String path) {
    return KEPT_FIELDS.get(path);
  }

  /**
   * Whether a read hands the rows of a dataset to a part, whole or in part.
   *
   * @param path the dataset path
   * @return {@code true} for a held dataset and one a part reads in part
   */
  static boolean isRead(@NotNull String path) {
    return isHeld(path) || keptFields(path) != null;
  }

  /**
   * Whether a part reads an object of the file as one row rather than as a dataset of rows.
   *
   * @param path the object's path, e.g. {@code shipStorePledges.snapshot}
   * @return {@code true} for an object a part reads whole
   */
  static boolean isValue(@NotNull String path) {
    return P4kReducedPledges.VALUES.contains(path);
  }

  /**
   * Hands one row of a dataset a read hands to a part to that part.
   *
   * @param path the dataset path, one {@link #isRead} accepts
   * @param row the row; for a dataset read in part, its {@link #keptFields} only
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    rowKeys.accept(path, row);
    if (PUBLIC_NAMES.equals(path) || GAME_TEXTS.equals(path)) {
      texts.accept(row);
    } else if (P4kReducedItems.PATHS.contains(path)) {
      items.accept(path, row);
    } else if (P4kReducedItemStats.Paths.RESOURCE_COMPONENTS.equals(path)) {
      stats.accept(path, row);
      loadoutValues.accept(path, row);
    } else if (P4kReducedLoadoutValues.PATHS.contains(path)) {
      loadoutValues.accept(path, row);
    } else if (P4kReducedPowerPools.NETWORKS.equals(path)) {
      powerPools.accept(row);
    } else if (P4kReducedItemStats.PATHS.contains(path)
        || P4kReducedItemStats.Paths.VEHICLE_ARMOR.equals(path)) {
      stats.accept(path, row);
    } else if (P4kReducedFuelTanks.CONTAINERS.equals(path)) {
      fuelTanks.accept(row);
    } else if (P4kReducedMiningLasers.LASERS.equals(path)) {
      miningLasers.accept(row);
    } else if (P4kReducedItemPorts.PORTS.equals(path)) {
      itemPorts.accept(row);
    } else if (P4kReducedCargoGrids.PATHS.contains(path)) {
      cargoGrids.accept(path, row);
    } else if (P4kReducedShips.PATHS.contains(path)) {
      ships.accept(path, row);
    } else if (P4kReducedResources.PATHS.contains(path)) {
      resources.accept(path, row);
    } else if (P4kReducedCargoLoading.PATHS.contains(path)) {
      cargoLoading.accept(row);
    } else if (P4kReducedStarmap.PATHS.contains(path)) {
      starmap.accept(path, row);
    } else if (P4kReducedJumpPoints.PATHS.contains(path)) {
      jumpPoints.accept(path, row);
    } else if (P4kReducedStarmapAmenities.AMENITIES.equals(path)) {
      starmapAmenities.accept(row);
    } else if (P4kReducedJurisdictions.JURISDICTIONS.equals(path)) {
      jurisdictions.accept(row);
    } else if (P4kReducedStorage.INVENTORIES.equals(path)) {
      storage.accept(row);
    } else if (P4kReducedBlueprints.PATHS.contains(path)) {
      blueprints.accept(path, row);
    } else if (P4kReducedListings.PATHS.contains(path)) {
      listings.accept(path, row);
    } else if (P4kReducedPledges.PATHS.contains(path)) {
      pledges.accept(path, row);
    } else if (P4kReducedContracts.KEPT_FIELDS.containsKey(path)) {
      acceptContractRow(path, row);
    } else if (P4kReducedReputation.PATHS.contains(path)) {
      reputation.accept(path, row);
    } else if (P4kReducedPerkLists.PERK_LISTS.equals(path)) {
      perkLists.accept(row);
    } else if (P4kReducedGameFactions.FACTIONS.equals(path)) {
      gameFactions.accept(row);
    } else if (P4kReducedBlueprintPools.PATHS.contains(path)) {
      blueprintPools.accept(path, row);
    } else if (P4kReducedContractScenarios.PATHS.contains(path)) {
      scenarios.accept(path, row);
    } else {
      throw new IllegalArgumentException("Not a read dataset: " + path);
    }
  }

  /**
   * Assembles the catalogue; the head gains the completeness of the pledge dataset, which the file
   * states in the dataset itself rather than in its completeness rows (REQ-P4K-087), and loses that
   * of every kind built from rows whose key cannot be read (REQ-P4K-003). Of several records of one
   * GUID the catalogue lists the first (REQ-P4K-082).
   *
   * @param stated the head as the file states it
   * @return the catalogue
   */
  @NotNull
  P4kCatalogue build(@NotNull P4kCatalogueHead stated) {
    P4kCatalogueHead head = rowKeys.narrow(stated);
    P4kShipStorePledges shipStorePledges = pledges.build();
    P4kSourced<Map<P4kCargoShape, P4kValueOrigin>> containerShapes = items.containerShapes();
    boolean cargoComplete = head.isComplete(P4kCatalogue.CARGO_CONTAINERS);
    return new P4kCatalogue(
            head.withCompleteness(
                P4kKind.SHIP_PLEDGE,
                shipStorePledges.isComplete(head.exportComplete()) && isPledgeReadable(head)),
            listings.manufacturers(texts),
            items.build(
                texts,
                stats,
                fuelTanks,
                miningLasers,
                itemPorts,
                head.isComplete(P4kKind.ITEM),
                guid -> loadoutValues.of(guid, cargoGrids.grid(guid, containerShapes))),
            ships.build(
                texts,
                guid ->
                    cargoGrids.containerSizes(
                        ships.cargo().freightMounts(guid), containerShapes, cargoComplete),
                powerPools),
            resources.commodities(texts),
            blueprints.blueprints(texts, head.isComplete(P4kKind.BLUEPRINT)),
            starmap.build(
                texts,
                storage,
                jumpPoints,
                starmapAmenities,
                jurisdictions,
                head.isComplete(P4kKind.STARMAP_OBJECT)),
            listings.shops(),
            listings.storeSlugs(),
            shipStorePledges,
            listings.paints(),
            resources.groups(texts, head.isComplete(P4kKind.RESOURCE_GROUP)),
            resources.types(texts),
            cargoLoading.build(),
            blueprints.categories(texts),
            blueprintPools.build(texts, head.isComplete(P4kKind.BLUEPRINT_POOL)),
            blueprints.references(texts),
            reputation.build(texts, perkLists.build(texts), gameFactions.build(texts)),
            new P4kContractCatalogue(contracts.build(texts), scenarios.build()),
            texts.byKey())
        .firstRecords();
  }

  private static boolean isPledgeReadable(@NotNull P4kCatalogueHead head) {
    return head.unreadKeys().stream()
        .noneMatch(key -> P4kReducedPledges.PATHS.contains(key.dataset()));
  }

  /**
   * Hands a row of a contract dataset to the contracts and, for a contract row, to the reputation,
   * which reads the scopes a released contract grants from it.
   *
   * @param path the dataset path, a key of {@link P4kReducedContracts#KEPT_FIELDS}
   * @param row the row's kept fields
   */
  private void acceptContractRow(@NotNull String path, @NotNull JsonNode row) {
    contracts.accept(path, row);
    if (P4kReducedReputation.KEPT_FIELDS.containsKey(path)) {
      reputation.accept(path, row);
    }
  }

  /**
   * Collects the datasets every part reads.
   *
   * @return the held dataset paths
   */
  @NotNull
  private static Set<String> held() {
    Set<String> held = new HashSet<>(Set.of(PUBLIC_NAMES, GAME_TEXTS));
    held.addAll(P4kReducedItems.PATHS);
    held.addAll(P4kReducedItemStats.PATHS);
    held.add(P4kReducedItemStats.Paths.VEHICLE_ARMOR);
    held.add(P4kReducedFuelTanks.CONTAINERS);
    held.add(P4kReducedMiningLasers.LASERS);
    held.addAll(P4kReducedLoadoutValues.PATHS);
    held.add(P4kReducedPowerPools.NETWORKS);
    held.add(P4kReducedItemPorts.PORTS);
    held.addAll(P4kReducedCargoGrids.PATHS);
    held.addAll(P4kReducedShips.PATHS);
    held.addAll(P4kReducedPledges.PATHS);
    held.addAll(P4kReducedResources.PATHS);
    held.addAll(P4kReducedCargoLoading.PATHS);
    held.addAll(P4kReducedStarmap.PATHS);
    held.addAll(P4kReducedJumpPoints.PATHS);
    held.add(P4kReducedStarmapAmenities.AMENITIES);
    held.add(P4kReducedJurisdictions.JURISDICTIONS);
    held.add(P4kReducedStorage.INVENTORIES);
    held.addAll(P4kReducedBlueprints.PATHS);
    held.addAll(P4kReducedListings.PATHS);
    held.addAll(P4kReducedReputation.PATHS);
    held.add(P4kReducedPerkLists.PERK_LISTS);
    held.add(P4kReducedGameFactions.FACTIONS);
    held.addAll(P4kReducedBlueprintPools.PATHS);
    held.addAll(P4kReducedContractScenarios.PATHS);
    return Set.copyOf(held);
  }

  /**
   * Merges the fields the parts keep of the datasets they read in part.
   *
   * @return the kept fields by dataset path
   */
  @NotNull
  private static Map<String, Set<String>> keptFieldsByPath() {
    Map<String, Set<String>> kept = new HashMap<>();
    for (Map<String, Set<String>> part :
        List.of(P4kReducedReputation.KEPT_FIELDS, P4kReducedContracts.KEPT_FIELDS)) {
      part.forEach(
          (path, fields) -> kept.computeIfAbsent(path, _ -> new HashSet<>()).addAll(fields));
    }
    kept.replaceAll((_, fields) -> Set.copyOf(fields));
    return Map.copyOf(kept);
  }
}
