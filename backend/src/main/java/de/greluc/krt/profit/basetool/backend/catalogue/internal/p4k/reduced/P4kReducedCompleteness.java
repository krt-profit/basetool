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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKindCompleteness;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Maps the selections of the reduced catalogue's {@code completeness} rows onto the completeness
 * per kind of the model: a kind is complete when the export is complete and every dataset it is
 * built from holds rows and is listed with the full selection. The selection alone does not tell:
 * p4kx states {@code all} for a dataset whose component type the game no longer has as well.
 */
final class P4kReducedCompleteness {

  /** The selection of a dataset that lists every record. */
  private static final String ALL = "all";

  /**
   * The restricted selections that still list every record a kind is built from: the loadouts of
   * ship and vehicle roots are every loadout the import stores, the placements of bound starmap
   * objects are every placement an object the import stores can have, the containers of fuel tank
   * owners are every container a fuel tank holds, the lasers of exported items are every laser an
   * item can have, and the explosives of missiles and of bombs are every explosion such an item can
   * have.
   */
  private static final Map<String, String> SUFFICIENT_SELECTIONS =
      Map.of(
          P4kCatalogue.LOADOUTS,
          "shipAndVehicleRoots",
          P4kReducedStarmap.PLACEMENTS,
          "boundStarmapObjects",
          P4kReducedFuelTanks.CONTAINERS,
          P4kReducedFuelTanks.SELECTION,
          P4kReducedMiningLasers.LASERS,
          P4kReducedMiningLasers.SELECTION,
          P4kReducedLoadoutValues.EXPLOSIVES,
          P4kReducedLoadoutValues.EXPLOSIVES_SELECTION,
          P4kReducedLoadoutValues.BOMBS,
          P4kReducedLoadoutValues.BOMBS_SELECTION);

  /**
   * The datasets each kind of the model and the items' default mounts are built from; a kind counts
   * as complete only when all of them are, because a complete kind lets the import retire records
   * and remove values the catalogue no longer states.
   */
  private static final Map<String, Set<String>> SOURCES =
      Map.ofEntries(
          Map.entry(
              P4kKind.MANUFACTURER.getCatalogueField(), Set.of(P4kReducedListings.MANUFACTURERS)),
          Map.entry(P4kKind.ITEM.getCatalogueField(), itemSources()),
          Map.entry(P4kKind.SHIP.getCatalogueField(), P4kReducedShips.PATHS),
          Map.entry(
              P4kKind.COMMODITY.getCatalogueField(),
              Set.of(P4kReducedResources.COMMODITIES, P4kReducedResources.PRESENTATION)),
          Map.entry(
              P4kKind.BLUEPRINT.getCatalogueField(),
              Set.of(
                  P4kReducedBlueprints.BLUEPRINTS,
                  P4kReducedBlueprints.PRESENTATION,
                  P4kReducedBlueprints.TIERS,
                  P4kReducedBlueprints.PROPERTIES,
                  P4kReducedBlueprints.PROCESSES)),
          Map.entry(P4kKind.STARMAP_OBJECT.getCatalogueField(), P4kReducedStarmap.PATHS),
          Map.entry(P4kKind.SHOP.getCatalogueField(), Set.of(P4kReducedListings.SHOPS)),
          Map.entry(
              P4kKind.RESOURCE_GROUP.getCatalogueField(),
              Set.of(P4kReducedResources.GROUPS, P4kReducedResources.PARENTS)),
          Map.entry(
              P4kKind.BLUEPRINT_CATEGORY.getCatalogueField(),
              Set.of(P4kReducedBlueprints.CATEGORIES)),
          Map.entry(
              P4kKind.REPUTATION_STANDING.getCatalogueField(),
              Set.of(P4kReducedReputation.STANDINGS)),
          Map.entry(
              P4kKind.REPUTATION_SCOPE.getCatalogueField(), Set.of(P4kReducedReputation.SCOPES)),
          Map.entry(
              P4kKind.REPUTATION_CONTEXT.getCatalogueField(),
              Set.of(P4kReducedReputation.CONTEXTS)),
          Map.entry(
              P4kKind.FACTION_REPUTATION.getCatalogueField(),
              Set.of(P4kReducedReputation.FACTIONS)),
          Map.entry(
              P4kKind.REPUTATION_PERK_LIST.getCatalogueField(),
              Set.of(P4kReducedPerkLists.PERK_LISTS)),
          Map.entry(
              P4kKind.GAME_FACTION.getCatalogueField(), Set.of(P4kReducedGameFactions.FACTIONS)),
          Map.entry(P4kKind.BLUEPRINT_POOL.getCatalogueField(), P4kReducedBlueprintPools.PATHS),
          Map.entry(P4kKind.CONTRACT.getCatalogueField(), P4kReducedContracts.PATHS),
          Map.entry(
              P4kKind.CONTRACT_SCENARIO.getCatalogueField(), P4kReducedContractScenarios.PATHS),
          Map.entry(P4kCatalogue.PAINTS, Set.of(P4kReducedListings.PAINTS)),
          Map.entry(P4kKind.RESOURCE_TYPE.getCatalogueField(), Set.of(P4kReducedResources.TYPES)),
          Map.entry(P4kKind.CARGO_LOADING_RULE.getCatalogueField(), P4kReducedCargoLoading.PATHS),
          Map.entry(P4kCatalogue.LOADOUTS, Set.of(P4kCatalogue.LOADOUTS)),
          Map.entry(P4kCatalogue.DEFAULT_MOUNTS, Set.of(P4kCatalogue.LOADOUTS)),
          Map.entry(P4kCatalogue.FUEL_TANKS, Set.of(P4kReducedFuelTanks.CONTAINERS)),
          Map.entry(P4kCatalogue.MINING_LASERS, Set.of(P4kReducedMiningLasers.LASERS)),
          Map.entry(P4kCatalogue.VEHICLE_ARMOR, Set.of(P4kReducedItemStats.Paths.VEHICLE_ARMOR)),
          Map.entry(P4kCatalogue.ITEM_LOADOUTS, Set.of(P4kCatalogue.LOADOUTS)),
          Map.entry(P4kCatalogue.ITEM_PORTS, Set.of(P4kReducedItemPorts.PORTS)),
          Map.entry(
              P4kCatalogue.CARGO_CONTAINERS,
              Set.of(
                  P4kReducedCargoGrids.FACILITIES,
                  P4kReducedCargoGrids.MOUNTS,
                  P4kReducedItems.DEFINITIONS)),
          Map.entry(
              P4kCatalogue.CARGO_GRIDS,
              Set.of(P4kReducedCargoGrids.FACILITIES, P4kReducedItems.DEFINITIONS)),
          Map.entry(
              P4kCatalogue.MISSILES,
              Set.of(P4kReducedLoadoutValues.EXPLOSIVES, P4kReducedLoadoutValues.BOMBS)),
          Map.entry(
              P4kCatalogue.RESOURCE_OUTPUT, Set.of(P4kReducedItemStats.Paths.RESOURCE_COMPONENTS)),
          Map.entry(P4kCatalogue.SIGNATURES, Set.of(P4kReducedItemStats.Paths.RESOURCE_COMPONENTS)),
          Map.entry(
              P4kCatalogue.FLIGHT_CONTROLLERS, Set.of(P4kReducedLoadoutValues.FLIGHT_CONTROL)),
          Map.entry(P4kCatalogue.PILOT_CONTROL, Set.of(P4kReducedLoadoutValues.TURRETS)),
          Map.entry(
              P4kCatalogue.UNSTATED_DRAW, Set.of(P4kReducedItemStats.Paths.RESOURCE_COMPONENTS)),
          Map.entry(P4kCatalogue.STORAGE_REGISTRATIONS, Set.of(P4kReducedStorage.INVENTORIES)),
          Map.entry(P4kCatalogue.EARNED_SCOPES, Set.of(P4kReducedReputation.CONTRACTS)));

  /**
   * The fields that need every row of their datasets, so a sufficient restricted selection does not
   * count for them: the loadouts of ship and vehicle roots leave out the item roots the item
   * loadouts are built from.
   */
  private static final Set<String> ALL_ROWS = Set.of(P4kCatalogue.ITEM_LOADOUTS);

  /** Every dataset some kind is built from. */
  private static final Set<String> SOURCE_PATHS =
      SOURCES.values().stream().flatMap(Set::stream).collect(Collectors.toUnmodifiableSet());

  /** Non-instantiable holder of static helpers. */
  private P4kReducedCompleteness() {}

  /**
   * Collects the datasets the items are built from: their rows, their definitions and every stat
   * source.
   *
   * @return the dataset paths
   */
  @NotNull
  @Unmodifiable
  private static Set<String> itemSources() {
    Set<String> paths = new HashSet<>(P4kReducedItems.PATHS);
    paths.addAll(P4kReducedItemStats.PATHS);
    return Set.copyOf(paths);
  }

  /**
   * Whether a dataset is one a kind is built from, so that its completeness row counts.
   *
   * @param path the dataset path
   * @return {@code true} for a dataset of {@link #SOURCES}
   */
  static boolean isSource(@NotNull String path) {
    return SOURCE_PATHS.contains(path);
  }

  /**
   * Maps the selections of the completeness rows onto the kinds.
   *
   * @param selections the selection of each dataset, from its first completeness row
   * @param filled the datasets the export could read and lists at least one row of
   * @param exportComplete whether the export read every entry it asked for
   * @return the completeness per catalogue field of the model
   */
  @NotNull
  @Unmodifiable
  static Map<String, P4kKindCompleteness> of(
      @NotNull Map<String, String> selections,
      @NotNull Set<String> filled,
      boolean exportComplete) {
    Map<String, P4kKindCompleteness> out = new HashMap<>();
    SOURCES.forEach((field, paths) -> {
      boolean allRows = ALL_ROWS.contains(field);
      boolean full =
          exportComplete
              && paths.stream().allMatch(path -> isFull(path, selections.get(path), allRows));
      out.put(field, new P4kKindCompleteness(status(filled.containsAll(paths), full), null));
    });
    return Map.copyOf(out);
  }

  /**
   * Takes away the completeness of everything built from datasets that do not tell of every record.
   *
   * @param completeness the completeness per catalogue field
   * @param datasets the dataset paths
   * @return the completeness with each complete field built from one of them partial
   */
  @NotNull
  @Unmodifiable
  static Map<String, P4kKindCompleteness> without(
      @NotNull Map<String, P4kKindCompleteness> completeness, @NotNull Set<String> datasets) {
    Map<String, P4kKindCompleteness> out = new HashMap<>(completeness);
    out.replaceAll((field, stated) -> {
      boolean touched = !Collections.disjoint(SOURCES.getOrDefault(field, Set.of()), datasets);
      return touched && stated.isComplete()
          ? new P4kKindCompleteness(P4kKindCompleteness.PARTIAL, null)
          : stated;
    });
    return Map.copyOf(out);
  }

  /**
   * Names the completeness of a kind.
   *
   * @param filled whether every dataset of the kind holds rows
   * @param full whether the export lists every row of them
   * @return the status
   */
  @NotNull
  private static String status(boolean filled, boolean full) {
    if (!filled) {
      return P4kKindCompleteness.EMPTY;
    }
    return full ? P4kKindCompleteness.COMPLETE : P4kKindCompleteness.PARTIAL;
  }

  /**
   * Whether a dataset's selection lists every record the import reads from it.
   *
   * @param path the dataset path
   * @param selection its selection, or {@code null} when the completeness rows lack it
   * @param allRows whether the field needs every row, so only {@code all} counts
   * @return {@code true} for {@code all}, and for a sufficient restricted selection unless the
   *     field needs every row
   */
  private static boolean isFull(@NotNull String path, @Nullable String selection, boolean allRows) {
    return ALL.equals(selection)
        || (!allRows && selection != null && selection.equals(SUFFICIENT_SELECTIONS.get(path)));
  }
}
