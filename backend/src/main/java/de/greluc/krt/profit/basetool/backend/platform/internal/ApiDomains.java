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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The business domain each REST controller belongs to, as the OpenAPI document tags it
 * (REQ-API-018).
 *
 * <p>The table is the controller-to-domain map of the REST API cut ({@code
 * docs/archive/modularisation/rest-api-cut.md}, "Today's surface") plus the modules added since: 25
 * domains, every controller in exactly one. A controller missing here is tagged {@link
 * #UNASSIGNED}, which the document assertions refuse.
 */
public final class ApiDomains {

  /** The tag of an operation whose controller the table does not name. */
  public static final String UNASSIGNED = "unassigned";

  /** Controller simple name to its domain. */
  private static final Map<String, String> BY_CONTROLLER =
      Map.ofEntries(
          Map.entry("AccountRemovalController", "identity"),
          Map.entry("ActiveOrgUnitChoiceController", "identity"),
          Map.entry("AdminController", "identity"),
          Map.entry("AdminDataExportController", "identity"),
          Map.entry("AdminDefaultBlueprintController", "blueprint"),
          Map.entry("AdminDeletionRequestController", "identity"),
          Map.entry("AdminExchangeBulkUndoController", "exchange"),
          Map.entry("AdminExchangeRegistryController", "exchange"),
          Map.entry("AdminGameItemController", "catalogue"),
          Map.entry("AdminLoanerMatrixController", "catalogue"),
          Map.entry("AdminLoanerMatrixTextController", "catalogue"),
          Map.entry("AdminLoanerPairController", "catalogue"),
          Map.entry("AdminP4kCorrectionController", "catalogue"),
          Map.entry("AdminP4kImportController", "catalogue"),
          Map.entry("AdminP4kImportReportController", "catalogue"),
          Map.entry("AdminP4kReviewWorkspaceController", "catalogue"),
          Map.entry("AdminP4kScmdbController", "catalogue"),
          Map.entry("AdminPatchChangeController", "patchchange"),
          Map.entry("HomeLocationController", "patchchange"),
          Map.entry("AdminStarmapController", "catalogue"),
          Map.entry("AdminShopController", "catalogue"),
          Map.entry("AdminFactionLinkController", "catalogue"),
          Map.entry("AdminPersonSearchController", "identity"),
          Map.entry("AdminPersonalBlueprintController", "blueprint"),
          Map.entry("BlueprintAliasReviewController", "blueprint"),
          Map.entry("AdminMemberReputationController", "reputation"),
          Map.entry("AdminPersonalInventoryController", "personalinventory"),
          Map.entry("AdminQualityTierController", "catalogue"),
          Map.entry("AdminTermsController", "identity"),
          Map.entry("AnnouncementController", "dashboard"),
          Map.entry("AnnouncementReadController", "identity"),
          Map.entry("AuditAdminController", "audit"),
          Map.entry("BankAccountController", "bank"),
          Map.entry("BankAdminController", "bank"),
          Map.entry("BankBookingController", "bank"),
          Map.entry("BankDashboardController", "bank"),
          Map.entry("BankExportController", "bank"),
          Map.entry("BankGrantController", "bank"),
          Map.entry("BankHolderController", "bank"),
          Map.entry("BankMemberSearchController", "identity"),
          Map.entry("BankRequestController", "bank"),
          Map.entry("BasetoolErrorController", "admin-system"),
          Map.entry("BlueprintController", "blueprint"),
          Map.entry("BlueprintProductController", "blueprint"),
          Map.entry("CatalogueCorrectionMarkerController", "catalogue"),
          Map.entry("CityController", "catalogue"),
          Map.entry("ConnectedAppsController", "exchange"),
          Map.entry("DataExportController", "identity"),
          Map.entry("DeletionRequestController", "identity"),
          Map.entry("DiscordAccountExistenceController", "identity"),
          Map.entry("DiscordRegistrationAdminController", "identity"),
          Map.entry("DiscordRegistrationMergeController", "identity"),
          Map.entry("ExchangeAccountCheckController", "exchange"),
          Map.entry("ExchangeBankController", "exchange"),
          Map.entry("ExchangeBankQueueController", "exchange"),
          Map.entry("ExchangeBankRequestController", "exchange"),
          Map.entry("ExchangeBlueprintController", "exchange"),
          Map.entry("ExchangeCatalogController", "exchange"),
          Map.entry("ExchangeCatalogSnapshotController", "exchange"),
          Map.entry("ExchangeDemandController", "exchange"),
          Map.entry("ExchangeDraftController", "exchange"),
          Map.entry("ExchangeInstallationController", "exchange"),
          Map.entry("ExchangeJobOrderController", "exchange"),
          Map.entry("ExchangeJobOrderWriteController", "exchange"),
          Map.entry("ExchangeLoadoutController", "exchange"),
          Map.entry("ExchangeLoadoutShareController", "exchange"),
          Map.entry("ExchangeLoanerController", "exchange"),
          Map.entry("ExchangeLoanerMatrixController", "exchange"),
          Map.entry("ExchangeNameWithholdingController", "exchange"),
          Map.entry("ExchangeOrgStockController", "exchange"),
          Map.entry("ExchangeOrgUnitController", "exchange"),
          Map.entry("ExchangePatchChangeController", "exchange"),
          Map.entry("ExchangePublicCatalogSnapshotController", "exchange"),
          Map.entry("ExchangeRefineryOrderController", "exchange"),
          Map.entry("ExchangeShipController", "exchange"),
          Map.entry("ExchangeStockController", "exchange"),
          Map.entry("ExchangeStoreChoiceController", "exchange"),
          Map.entry("ExchangeSavedTradeRouteController", "exchange"),
          Map.entry("ExchangeTradeFlightController", "exchange"),
          Map.entry("ExchangeStopRatingController", "exchange"),
          Map.entry("ExchangeTradeRouteController", "exchange"),
          Map.entry("ExchangeTradeRouteEditController", "exchange"),
          Map.entry("ExchangeTradeRouteJobController", "exchange"),
          Map.entry("ExchangeTradeRouteOpeningController", "exchange"),
          Map.entry("FrequencyTypeController", "catalogue"),
          Map.entry("GameItemController", "joborder"),
          Map.entry("HangarController", "hangar"),
          Map.entry("HangarLoanerController", "hangar"),
          Map.entry("InventoryItemController", "inventory"),
          Map.entry("ItemCatalogueDetailsController", "catalogue"),
          Map.entry("JobOrderAssigneeController", "joborder"),
          Map.entry("JobOrderController", "joborder"),
          Map.entry("JobOrderSupportController", "joborder"),
          Map.entry("JobOrderCreateOptionsController", "joborder"),
          Map.entry("JobOrderMoneyHolderIdentityController", "joborder"),
          Map.entry("JobOrderMoneyRecipientIdentityController", "joborder"),
          Map.entry("JobOrderMoneyController", "joborder"),
          Map.entry("JobOrderMoneyCorrectionController", "joborder"),
          Map.entry("JobOrderMoneySettlementController", "joborder"),
          Map.entry("JobOrderMoneyReassignmentController", "joborder"),
          Map.entry("JobOrderHandoverController", "joborder"),
          Map.entry("JobOrderItemStockController", "joborder"),
          Map.entry("JobOrderMaterialController", "joborder"),
          Map.entry("JobOrderMaterialDemandSummaryController", "joborder"),
          Map.entry("JobOrderNumberLookupController", "joborder"),
          Map.entry("JobOrderSettingsController", "joborder"),
          Map.entry("JobTypeController", "catalogue"),
          Map.entry("KommandoGroupController", "orgunit"),
          Map.entry("LeitungController", "leadership"),
          Map.entry("LoadoutCalculationController", "loadout"),
          Map.entry("LoadoutCandidateController", "loadout"),
          Map.entry("LoadoutComparisonController", "loadout"),
          Map.entry("LoadoutController", "loadout"),
          Map.entry("LoadoutMarksController", "loadout"),
          Map.entry("LoadoutNoteController", "loadout"),
          Map.entry("LoadoutShareController", "loadout"),
          Map.entry("LoadoutShareReportController", "loadout"),
          Map.entry("LoadoutSlotController", "loadout"),
          Map.entry("LoadoutValueReportController", "loadout"),
          Map.entry("LocationController", "catalogue"),
          Map.entry("ManufacturerController", "catalogue"),
          Map.entry("ManufacturerWikiIdentityController", "catalogue"),
          Map.entry("MaterialCategoryController", "catalogue"),
          Map.entry("MaterialClaimController", "joborder"),
          Map.entry("MaterialCollectionController", "joborder"),
          Map.entry("MaterialContributionController", "joborder"),
          Map.entry("MaterialController", "catalogue"),
          Map.entry("MaterialExchangeController", "materialexchange"),
          Map.entry("MaterialExternalAliasController", "catalogue"),
          Map.entry("MaterialRequestController", "materialexchange"),
          Map.entry("MeController", "identity"),
          Map.entry("MeasurementController", "starmap"),
          Map.entry("MyBlueprintSharingController", "identity"),
          Map.entry("MyHomeLocationController", "identity"),
          Map.entry("MyPayoutPreferenceController", "identity"),
          Map.entry("MySalePriceBasisController", "inventory"),
          Map.entry("MySelectionSaleValueController", "inventory"),
          Map.entry("MemberLoadoutController", "loadout"),
          Map.entry("MemberMembershipController", "identity"),
          Map.entry("MissionCheckInController", "mission"),
          Map.entry("MissionController", "mission"),
          Map.entry("MissionFinanceEntryController", "mission"),
          Map.entry("MissionNextSummaryController", "mission"),
          Map.entry("MissionPlanController", "mission"),
          Map.entry("MissionRosterController", "mission"),
          Map.entry("MissionScheduleController", "mission"),
          Map.entry("MissionStructureController", "mission"),
          Map.entry("MissionLoadoutController", "loadout"),
          Map.entry("MissionUnitLoadoutController", "mission"),
          Map.entry("MissionTemplateApplicationController", "mission"),
          Map.entry("MissionTemplateController", "mission"),
          Map.entry("MyRegistrationStatusController", "identity"),
          Map.entry("NavigationDashboardCatalogueController", "navigation"),
          Map.entry("NavigationDashboardController", "navigation"),
          Map.entry("NavigationPreferencesController", "navigation"),
          Map.entry("NotificationController", "notification"),
          Map.entry("NotificationRuleController", "notification"),
          Map.entry("OperationController", "operation"),
          Map.entry("OperationRoutesController", "operation"),
          Map.entry("OrgHierarchyController", "orgunit"),
          Map.entry("OrgUnitBankController", "bank"),
          Map.entry("OrgUnitController", "orgunit"),
          Map.entry("OutpostController", "catalogue"),
          Map.entry("PersonalBlueprintController", "blueprint"),
          Map.entry("PersonalBlueprintOverviewController", "blueprint"),
          Map.entry("MemberReputationController", "reputation"),
          Map.entry("MemberReputationSharingController", "reputation"),
          Map.entry("ReputationUnitOverviewController", "reputation"),
          Map.entry("PersonalInventoryController", "personalinventory"),
          Map.entry("PoiController", "catalogue"),
          Map.entry("ProfitCalculationController", "catalogue"),
          Map.entry("QualityTierController", "catalogue"),
          Map.entry("RefineryImportController", "refinery"),
          Map.entry("RefineryLocationYieldController", "refinery"),
          Map.entry("RefineryOrderController", "refinery"),
          Map.entry("RefinerySettingsController", "refinery"),
          Map.entry("RefiningMethodController", "catalogue"),
          Map.entry("FlightHistoryController", "traderoute"),
          Map.entry("FlightsController", "traderoute"),
          Map.entry("SavedRoutesController", "traderoute"),
          Map.entry("SharedRoutesController", "traderoute"),
          Map.entry("StopRatingsController", "traderoute"),
          Map.entry("ShareCodeController", "sharing"),
          Map.entry("SharedLoadoutController", "loadout"),
          Map.entry("SharingBanController", "loadout"),
          Map.entry("ShipLoadoutController", "catalogue"),
          Map.entry("ShipTypeController", "catalogue"),
          Map.entry("SpaceStationController", "catalogue"),
          Map.entry("SpecialCommandController", "orgunit"),
          Map.entry("SpecialCommandMembershipController", "orgunit"),
          Map.entry("SquadronController", "orgunit"),
          Map.entry("SquadronMembershipController", "orgunit"),
          Map.entry("SquadronRoleController", "orgunit"),
          Map.entry("StarSystemController", "catalogue"),
          Map.entry("StarmapController", "starmap"),
          Map.entry("StarmapMatchController", "starmap"),
          Map.entry("StarmapPlaceController", "starmap"),
          Map.entry("StockLevelController", "inventory"),
          Map.entry("RouteChoicesController", "traderoute"),
          Map.entry("RouteJobsController", "traderoute"),
          Map.entry("MissionFlightsController", "traderoute"),
          Map.entry("MissionRoutesController", "traderoute"),
          Map.entry("UnitRoutesController", "traderoute"),
          Map.entry("StopOverheadsController", "traderoute"),
          Map.entry("TradeRouteAdminController", "traderoute"),
          Map.entry("TradeRouteStateController", "traderoute"),
          Map.entry("PurchasingAdminController", "purchasing"),
          Map.entry("PurchasingDealController", "purchasing"),
          Map.entry("PurchasingDelegateController", "purchasing"),
          Map.entry("PurchasingPartnerController", "purchasing"),
          Map.entry("PurchasingReportController", "purchasing"),
          Map.entry("PurchasingStateController", "purchasing"),
          Map.entry("SupplyAdminController", "supply"),
          Map.entry("SupplyDonationController", "supply"),
          Map.entry("SupplyNeedController", "supply"),
          Map.entry("SupplyStateController", "supply"),
          Map.entry("SupplyStatsController", "supply"),
          Map.entry("SyncReportController", "catalogue"),
          Map.entry("SystemSettingController", "admin-system"),
          Map.entry("TerminalController", "catalogue"),
          Map.entry("TermsController", "identity"),
          Map.entry("TermsDocumentController", "identity"),
          Map.entry("UnitLoadoutController", "loadout"),
          Map.entry("UserController", "identity"),
          Map.entry("UserProfileController", "identity"),
          Map.entry("UserRoleController", "identity"));

  /** Not instantiable. */
  private ApiDomains() {}

  /**
   * Names the domain a controller belongs to.
   *
   * @param controller the controller class, unproxied
   * @return the domain, or {@link #UNASSIGNED} when the table does not name the controller
   */
  @NotNull
  public static String of(@NotNull Class<?> controller) {
    return BY_CONTROLLER.getOrDefault(controller.getSimpleName(), UNASSIGNED);
  }

  /**
   * Lists every domain the table assigns.
   *
   * @return the distinct domain names
   */
  @NotNull
  @Unmodifiable
  public static Set<String> all() {
    return Set.copyOf(BY_CONTROLLER.values());
  }

  /**
   * Lists every controller the table names.
   *
   * @return the controller simple names
   */
  @NotNull
  @Unmodifiable
  public static Set<String> controllers() {
    return BY_CONTROLLER.keySet();
  }
}
