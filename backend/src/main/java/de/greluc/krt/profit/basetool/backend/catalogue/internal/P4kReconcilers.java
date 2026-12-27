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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Hands each kind of a catalogue to its reconciler in dependency order (REQ-P4K-007…044):
 * manufacturers before items and ships, resource groups before commodities, items, commodities and
 * blueprint categories before blueprints, the base kinds before the paints and loadouts that refer
 * to them, the starmap tree before the UEX locations' links to it, the shops before their terminal
 * links, and the reputation standings, scopes and contexts before the faction reputations.
 */
@Component
@RequiredArgsConstructor
class P4kReconcilers {

  private final P4kManufacturerReconciler manufacturerReconciler;
  private final P4kItemReconciler itemReconciler;
  private final P4kItemStatReconciler itemStatReconciler;
  private final P4kFireModeReconciler fireModeReconciler;
  private final P4kDefaultMountReconciler defaultMountReconciler;
  private final P4kFuelCapacityReconciler fuelCapacityReconciler;
  private final P4kMiningLaserReconciler miningLaserReconciler;
  private final P4kLoadoutValueReconciler loadoutValueReconciler;
  private final P4kItemTagReconciler itemTagReconciler;
  private final P4kItemPortReconciler itemPortReconciler;
  private final P4kShipReconciler shipReconciler;
  private final P4kResourceGroupReconciler resourceGroupReconciler;
  private final P4kResourceTypeReconciler resourceTypeReconciler;
  private final P4kCargoLoadingReconciler cargoLoadingReconciler;
  private final P4kCommodityReconciler commodityReconciler;
  private final P4kMaterialGroupReview materialGroupReview;
  private final P4kSourcelessMaterials sourcelessMaterials;
  private final P4kBlueprintCategoryReconciler blueprintCategoryReconciler;
  private final P4kBlueprintReconciler blueprintReconciler;
  private final P4kBlueprintPoolReconciler blueprintPoolReconciler;
  private final P4kPaintReconciler paintReconciler;
  private final P4kLoadoutReconciler loadoutReconciler;
  private final P4kStarmapReconciler starmapReconciler;
  private final P4kStarmapLinker starmapLinker;
  private final P4kStoragePlaceFollower storagePlaceFollower;
  private final P4kStoragePlaceReview storagePlaceReview;
  private final P4kSweeper sweeper;
  private final P4kShopReconciler shopReconciler;
  private final P4kShopLinker shopLinker;
  private final P4kReputationReconciler reputationReconciler;
  private final P4kContractReconciler contractReconciler;
  private final P4kContractScenarioReconciler contractScenarioReconciler;

  /**
   * Reconciles every kind of a catalogue: the base kinds with the items' fire modes (REQ-P4K-030),
   * default mounts (REQ-P4K-084), fuel tank capacities (REQ-P4K-100), mining lasers (REQ-P4K-105),
   * loadout values (REQ-P4K-119) and tags (REQ-P4K-102), the ships with the fuel capacity their
   * default loadouts sum to (REQ-P4K-031), the resource groups and resource types (REQ-P4K-113),
   * the cargo loading records (REQ-P4K-120), the commodities, the blueprint categories, the
   * blueprints and their pools (REQ-P4K-106), then the paints and the ship loadouts (REQ-P4K-040,
   * REQ-P4K-041), the starmap tree and its UEX links when the catalogue lists starmap objects
   * (REQ-P4K-034, REQ-P4K-035), then the storage places, which follow their station to a new GUID
   * (REQ-P4K-116) or go up for review (REQ-P4K-088), the shops with their item lists and terminal
   * links (REQ-P4K-042…044), and the reputation records (REQ-P4K-089, REQ-P4K-090), then the
   * contracts and contract scenarios (REQ-P4K-109).
   *
   * @param catalogue the catalogue
   * @param loadouts streams the catalogue's loadouts, which it does not hold in memory
   * @param context the run
   * @return the reconciliation inputs for review and reporting
   */
  Outcome reconcile(
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kLoadoutReconciler.LoadoutStream loadouts,
      @NotNull P4kImportContext context) {
    manufacturerReconciler.reconcile(catalogue.manufacturers(), context);
    itemReconciler.reconcile(catalogue, loadouts, context);
    itemStatReconciler.reconcile(catalogue, context);
    fireModeReconciler.reconcile(catalogue, context);
    defaultMountReconciler.reconcile(catalogue, context);
    fuelCapacityReconciler.reconcile(catalogue, context);
    miningLaserReconciler.reconcile(catalogue, context);
    loadoutValueReconciler.reconcile(catalogue, context);
    itemTagReconciler.reconcile(catalogue, context);
    itemPortReconciler.reconcile(catalogue, context);
    final List<P4kShipBaseRepairs.Repair> shipRepairs =
        shipReconciler.reconcile(P4kShipFuels.attach(catalogue, loadouts), loadouts, context);
    manufacturerReconciler.finish(catalogue, context);
    final P4kResourceTypes types = P4kResourceTypes.of(catalogue);
    resourceGroupReconciler.reconcile(catalogue, types, context);
    resourceTypeReconciler.reconcile(catalogue.resourceTypes(), context);
    cargoLoadingReconciler.reconcile(catalogue.cargoLoadingRules(), context);
    final P4kCommodityReconciler.Outcome commodities =
        commodityReconciler.reconcile(catalogue, types, context);
    blueprintCategoryReconciler.reconcile(catalogue.blueprintCategories(), context);
    final int ingredientsResolved = blueprintReconciler.reconcile(catalogue, types, context);
    blueprintPoolReconciler.reconcile(catalogue.blueprintPools(), context);
    paintReconciler.reconcile(catalogue, context);
    loadoutReconciler.reconcile(loadouts, catalogue, context);
    if (context.isApply()) {
      shipRepairs.forEach(repair -> repair.finish(context.getNow()));
    }
    final P4kShopLinker.Starmap starmap =
        catalogue.starmapObjects().isEmpty()
            ? shopLinker.storedStarmap(context)
            : reconcileStarmap(catalogue, context);
    shopLinker.link(
        shopReconciler.reconcile(catalogue.shops(), catalogue.head(), context),
        starmap,
        catalogue.starmapObjects(),
        context);
    reputationReconciler.reconcile(
        catalogue.reputation(), catalogue.head().isComplete(P4kCatalogue.EARNED_SCOPES), context);
    contractReconciler.reconcile(catalogue.contracts().contracts(), context);
    contractScenarioReconciler.reconcile(catalogue.contracts().scenarios(), context);
    return new Outcome(ingredientsResolved, commodities, shipRepairs.size());
  }

  /**
   * Reconciles the starmap tree, links the UEX locations to it and settles the storage places.
   *
   * @param catalogue the catalogue, which lists starmap objects
   * @param context the run
   * @return the starmap after the run, which the shops are linked over
   */
  @NotNull
  private P4kShopLinker.Starmap reconcileStarmap(
      @NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    boolean storageStated = catalogue.head().isComplete(P4kCatalogue.STORAGE_REGISTRATIONS);
    P4kStarmapTree tree =
        starmapReconciler.reconcile(catalogue.starmapObjects(), storageStated, context);
    P4kStarmapAbsence absence =
        P4kStarmapAbsence.of(
            catalogue, tree, sweeper.plan(catalogue, P4kKind.STARMAP_OBJECT, context));
    P4kStarmapLinker.Links links = starmapLinker.link(tree, absence, context);
    storagePlaceFollower.follow(links.storagePlaces(), tree, context);
    storagePlaceReview.review(tree, catalogue, absence, links.storagePlaces(), context);
    return new P4kShopLinker.Starmap(tree, links.terminalsByPlace());
  }

  /**
   * Hides or shows the materials no game source knows (REQ-P4K-075), then opens or settles the
   * resource-group cases of the materials left live after the sweep.
   *
   * @param outcome the commodities and their assigned groups
   * @param context the run
   */
  void reviewMaterials(@NotNull Outcome outcome, @NotNull P4kImportContext context) {
    sourcelessMaterials.review(
        outcome.commodities().known(), outcome.commodities().whole(), context);
    context.setAdminCategoriesRetired(materialGroupReview.review(outcome.commodities(), context));
  }

  /**
   * Reconciliation data used to finish review and reporting.
   *
   * @param ingredientsResolved the ingredient lines the blueprints resolved
   * @param commodities the resource groups assigned to commodities
   * @param shipBaseRepairs the confirmed ship repairs the run can finish
   */
  record Outcome(
      int ingredientsResolved,
      @NotNull P4kCommodityReconciler.Outcome commodities,
      int shipBaseRepairs) {}
}
