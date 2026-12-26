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

package de.greluc.krt.profit.basetool.frontend.audit.web;

import de.greluc.krt.profit.basetool.frontend.audit.client.AuditBackendClient;
import de.greluc.krt.profit.basetool.frontend.audit.model.AuditDomains;
import de.greluc.krt.profit.basetool.frontend.audit.model.AuditEventDto;
import de.greluc.krt.profit.basetool.frontend.audit.model.AuditRowView;
import de.greluc.krt.profit.basetool.frontend.bank.model.BankAuditEventDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeClientDto;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.kernel.web.RelayParams;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Controller for the admin-only unified audit-log page ({@code /admin/audit-log}, REQ-AUDIT-001,
 * ADR-0037), with one tab for the bank trail and one per generic audit area. Both row shapes are
 * adapted to {@link AuditRowView}.
 */
@Controller
@UsesLayoutModel
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
public class AdminAuditLogPageController {

  /** Audit-log page size; the table is dense and read-only, so a large page is fine. */
  private static final int AUDIT_PAGE_SIZE = 50;

  /** The bank tab is the default landing tab (the old {@code /admin/bank-audit} redirects here). */
  private static final String DEFAULT_DOMAIN = "BANK";

  /**
   * The tabs, in display order — shared with {@code AuditReportProxyController} through {@link
   * AuditDomains} so the page and its export/purge proxy cannot disagree about which tabs exist.
   */
  private static final List<String> DOMAINS = AuditDomains.ALL;

  /** Message-bundle key prefix for the bank event-type labels (their own namespace). */
  private static final String BANK_EVENT_PREFIX = "admin.bank.audit.event.";

  /** Message-bundle key prefix for the generic-area event-type labels. */
  private static final String GENERIC_EVENT_PREFIX = "admin.audit.event.";

  /**
   * The first-party client values the audit filter offers (REQ-AUDIT-005), in filter order; the
   * exchange registry's clients follow them, then {@link #TRAILING_CLIENT_IDS}.
   */
  private static final List<String> CLIENT_IDS = List.of("basetool-frontend", "basetool-android");

  /** The catch-all client values that close the filter list. */
  private static final List<String> TRAILING_CLIENT_IDS = List.of("other", "none");

  /** The event types offered in the per-tab filter dropdown, by domain (in a sensible order). */
  private static final Map<String, List<String>> EVENT_TYPES_BY_DOMAIN =
      Map.ofEntries(
          Map.entry(
              "BANK",
              List.of(
                  "ACCOUNT_CREATED",
                  "ACCOUNT_RENAMED",
                  "ACCOUNT_CLOSED",
                  "ACCOUNT_REOPENED",
                  "ACCOUNT_RESPONSIBLE_CHANGED",
                  "HOLDER_REGISTERED",
                  "HOLDER_DEACTIVATED",
                  "HOLDER_REACTIVATED",
                  "GRANT_CREATED",
                  "GRANT_UPDATED",
                  "GRANT_REVOKED",
                  "DEPOSIT_BOOKED",
                  "DEPOSIT_SPLIT_BOOKED",
                  "WITHDRAWAL_BOOKED",
                  "TRANSFER_BOOKED",
                  "HOLDER_TRANSFER",
                  "HOLDER_REBOOKED",
                  "TRANSACTION_REVERSED",
                  "WIPE_RESET_EXECUTED",
                  "STATEMENT_EXPORTED",
                  "MANAGEMENT_REPORT_EXPORTED",
                  "BOOKING_REQUEST_CREATED",
                  "BOOKING_REQUEST_CONFIRMED",
                  "FUNDS_AUTHORISED",
                  "BOOKING_REQUEST_REJECTED",
                  "BOOKING_REQUEST_CANCELLED",
                  "BOOKING_REQUEST_UPDATED",
                  "AUDIT_LOG_EXPORTED",
                  "AUDIT_LOG_PURGED",
                  "BALANCE_TARGET_SET",
                  "BALANCE_TARGET_CLEARED",
                  "BALANCE_VISIBILITY_GRANTED",
                  "BALANCE_VISIBILITY_REVOKED",
                  "APPROVAL_LIMIT_SET",
                  "APPROVAL_LIMIT_CLEARED",
                  "BOOKING_REQUEST_OWNER_APPROVAL_GRANTED",
                  "BOOKING_REQUEST_OWNER_APPROVAL_REVOKED",
                  "BOOKING_REQUEST_OWNER_APPROVAL_CONFIRMED",
                  "CARTEL_APPROVAL_TIERS_SET",
                  "CARTEL_APPROVAL_TIERS_CLEARED",
                  "HANDLE_SNAPSHOTS_ANONYMISED",
                  "NAME_RETENTION_APPLIED")),
          Map.entry(
              "INVENTORY",
              List.of(
                  "INVENTORY_ITEM_CREATED",
                  "INVENTORY_ITEM_CATALOGUE_REASSIGNED",
                  "MIN_STOCK_LEVEL_CATALOGUE_REASSIGNED",
                  "INVENTORY_ITEM_UPDATED",
                  "INVENTORY_QUANTITY_CORRECTED",
                  "INVENTORY_QUALITY_CORRECTED",
                  "INVENTORY_ITEM_MERGED",
                  "INVENTORY_ITEM_NOTE_UPDATED",
                  "INVENTORY_ALLOCATION_ADDED",
                  "INVENTORY_ALLOCATION_CHANGED",
                  "INVENTORY_ALLOCATION_REMOVED",
                  "INVENTORY_ITEM_CONSUMED",
                  "INVENTORY_ITEM_TRANSFERRED",
                  "INVENTORY_ITEM_SOLD",
                  "INVENTORY_ITEM_DEPERSONALIZED",
                  "INVENTORY_ITEM_PERSONALIZED",
                  "INVENTORY_ITEM_DELIVERY_TOGGLED",
                  "INVENTORY_BULK_CHECKED_OUT",
                  "INVENTORY_BULK_REBOOKED",
                  "INVENTORY_WIPED",
                  "INVENTORY_WIPED_BY_PATCH",
                  "INVENTORY_RECEIVED_FROM_REFINERY",
                  "INVENTORY_RECEIVED_FROM_PRODUCTION",
                  "INVENTORY_HANDED_OVER",
                  "INVENTORY_CONSUMED_BY_PRODUCTION",
                  "INVENTORY_ORG_RESTAMPED",
                  "INVENTORY_ORG_UNIT_CHANGED",
                  "INVENTORY_BULK_ORG_UNIT_CHANGED",
                  "INVENTORY_POOL_CHANGED",
                  "INVENTORY_STOLEN_MARKED",
                  "INVENTORY_STOLEN_UNMARKED",
                  "INVENTORY_BULK_STOLEN_CHANGED",
                  "INVENTORY_ITEM_RESTORED",
                  "MIN_STOCK_LEVEL_SET",
                  "MIN_STOCK_LEVEL_CHANGED",
                  "MIN_STOCK_LEVEL_REMOVED",
                  "MIN_STOCK_LEVEL_REMOVED_BY_CASCADE",
                  "INVENTORY_OWNER_REASSIGNED",
                  "INVENTORY_PURGED_ON_USER_DELETION",
                  "INVENTORY_AUDIT_EXPORTED",
                  "INVENTORY_AUDIT_PURGED")),
          Map.entry(
              "JOB_ORDER",
              List.of(
                  "JOB_ORDER_CREATED",
                  "JOB_ORDER_CREATED_VIA_CLIENT",
                  "JOB_ORDER_MONEY_PROVIDED",
                  "JOB_ORDER_MONEY_MOVED",
                  "JOB_ORDER_MONEY_BANK_DECIDED",
                  "JOB_ORDER_MONEY_CORRECTED",
                  "JOB_ORDER_MONEY_REASSIGNED",
                  "JOB_ORDER_MONEY_HOLDER_IDENTITY_CHANGED",
                  "JOB_ORDER_MONEY_RECIPIENT_CHANGED",
                  "JOB_ORDER_MONEY_TARGET_CHANGED",
                  "JOB_ORDER_TARGET_CHANGED_VIA_CLIENT",
                  "JOB_ORDER_ITEM_CATALOGUE_REASSIGNED",
                  "JOB_ORDER_ITEM_CREATED",
                  "JOB_ORDER_UPDATED",
                  "JOB_ORDER_COMMENT_CHANGED_VIA_CLIENT",
                  "JOB_ORDER_ITEM_UPDATED",
                  "JOB_ORDER_STATUS_CHANGED",
                  "JOB_ORDER_CANCELLED_VIA_CLIENT",
                  "JOB_ORDER_PRIORITY_CHANGED",
                  "JOB_ORDER_BLUEPRINT_COUNTING_CHANGED",
                  "JOB_ORDER_DELETED",
                  "JOB_ORDER_COMPLETED",
                  "JOB_ORDER_REASSIGNED",
                  "JOB_ORDER_ASSIGNEE_ADDED",
                  "JOB_ORDER_ASSIGNEE_REMOVED",
                  "JOB_ORDER_ASSIGNEE_NOTE_SET",
                  "JOB_ORDER_ASSIGNEE_NOTE_CLEARED",
                  "JOB_ORDER_EXTERNAL_ASSIGNEE_ADDED",
                  "JOB_ORDER_EXTERNAL_ASSIGNEE_REMOVED",
                  "JOB_ORDER_ASSIGNEE_AUTO_ADDED",
                  "JOB_ORDER_MATERIAL_UNLINKED",
                  "JOB_ORDER_INVENTORY_UNLINKED",
                  "JOB_ORDERS_STOCK_WIPED_BY_PATCH",
                  "JOB_ORDER_HANDOVER_CREATED",
                  "JOB_ORDER_ITEM_HANDOVER_CREATED",
                  "JOB_ORDER_PRODUCTION_BOOKED",
                  "JOB_ORDER_CLAIM_UPSERTED",
                  "JOB_ORDER_CLAIM_WITHDRAWN",
                  "JOB_ORDER_PARTICIPATION_ENROLLED",
                  "JOB_ORDER_PARTICIPATION_AUTO_ENROLLED",
                  "JOB_ORDER_PARTICIPATION_ENDED",
                  "JOB_ORDER_MONEY_COMMITMENT_CHANGED",
                  "JOB_ORDER_MONEY_CURRENCY_WIPED",
                  "QUALITY_TIER_CREATED",
                  "QUALITY_TIER_UPDATED",
                  "QUALITY_TIER_DEACTIVATED",
                  "QUALITY_TIER_DELETED",
                  "JOB_ORDER_AUDIT_EXPORTED",
                  "JOB_ORDER_AUDIT_PURGED")),
          Map.entry(
              "REFINERY",
              List.of(
                  "REFINERY_ORDER_CREATED",
                  "REFINERY_ORDER_UPDATED",
                  "REFINERY_ORDER_CANCELED",
                  "REFINERY_ORDER_DELETED",
                  "REFINERY_ORDER_RESTORED",
                  "REFINERY_ORDER_STORED",
                  "REFINERY_METHOD_CREATED",
                  "REFINERY_METHOD_UPDATED",
                  "REFINERY_METHOD_DELETED",
                  "REFINERY_METHODS_SYNCED",
                  "REFINERY_YIELDS_SYNCED",
                  "REFINERY_ORDERS_REASSIGNED",
                  "REFINERY_CATALOGUE_REASSIGNED",
                  "REFINERY_ORDERS_CANCELED_BY_PATCH",
                  "REFINERY_AUDIT_EXPORTED",
                  "REFINERY_AUDIT_PURGED")),
          Map.entry(
              "PERSONAL_INVENTORY",
              List.of(
                  "PERSONAL_INVENTORY_CREATED",
                  "PERSONAL_INVENTORY_UPDATED",
                  "PERSONAL_INVENTORY_DELETED",
                  "PERSONAL_DATA_PURGED_ON_USER_DELETION",
                  "PERSONAL_INVENTORY_AUDIT_EXPORTED",
                  "PERSONAL_INVENTORY_AUDIT_PURGED")),
          Map.entry(
              "MISSION",
              List.of(
                  "MISSION_CREATED",
                  "MISSION_UPDATED",
                  "MISSION_DELETED",
                  "MISSION_TEMPLATE_CREATED",
                  "MISSION_TEMPLATE_UPDATED",
                  "MISSION_TEMPLATE_DELETED",
                  "MISSION_PARTICIPANT_ADDED",
                  "MISSION_PARTICIPANT_REMOVED",
                  "MISSION_PARTICIPANT_UPDATED",
                  "MISSION_PARTICIPANT_CHECKED_IN",
                  "MISSION_PARTICIPANT_CHECKED_OUT",
                  "MISSION_UNIT_ADDED",
                  "MISSION_UNIT_UPDATED",
                  "MISSION_UNIT_LOADOUT_CHOSEN",
                  "MISSION_UNIT_REMOVED",
                  "MISSION_CREW_ADDED",
                  "MISSION_CREW_UPDATED",
                  "MISSION_CREW_REMOVED",
                  "MISSION_FREQUENCY_CHANGED",
                  "MISSION_FREQUENCY_REMOVED",
                  "MISSION_OWNER_CHANGED",
                  "MISSION_OWNING_ORG_UNIT_CHANGED",
                  "MISSION_PARTY_LEAD_CHANGED",
                  "MISSION_MANAGER_ADDED",
                  "MISSION_MANAGER_REMOVED",
                  "MISSION_FINANCE_ENTRY_CREATED",
                  "MISSION_FINANCE_ENTRY_UPDATED",
                  "MISSION_FINANCE_ENTRY_DELETED",
                  "MISSION_STEP_ADDED",
                  "MISSION_STEP_UPDATED",
                  "MISSION_STEP_REMOVED",
                  "MISSION_STEP_REORDERED",
                  "MISSION_STEP_DONE_CHANGED",
                  "MISSION_OBJECTIVE_ADDED",
                  "MISSION_OBJECTIVE_UPDATED",
                  "MISSION_OBJECTIVE_REMOVED",
                  "MISSION_OBJECTIVE_REORDERED",
                  "MISSION_CATALOGUE_REASSIGNED",
                  "MISSION_ROUTE_ADDED",
                  "MISSION_ROUTE_LABEL_CHANGED",
                  "MISSION_ROUTE_PLAN_UPDATED",
                  "MISSION_ROUTE_FLEET_CHANGED",
                  "MISSION_ROUTES_REORDERED",
                  "MISSION_ROUTE_REMOVED",
                  "MISSION_FLIGHT_STARTED",
                  "MISSION_FLIGHT_POSITION_STEPPED",
                  "MISSION_FLIGHT_LOADING_JOB_CHANGED",
                  "MISSION_FLIGHT_MARK_SET",
                  "MISSION_FLIGHT_MARK_CLEARED",
                  "MISSION_FLIGHT_EDIT_APPLIED",
                  "MISSION_FLIGHT_EDIT_UNDONE",
                  "MISSION_FLIGHT_EDIT_REDONE",
                  "MISSION_FLIGHT_ENDED",
                  "MISSION_AUDIT_EXPORTED",
                  "MISSION_AUDIT_PURGED")),
          Map.entry(
              "OPERATION",
              List.of(
                  "OPERATION_CREATED",
                  "OPERATION_UPDATED",
                  "OPERATION_DELETED",
                  "OPERATION_PAYOUT_TOGGLED",
                  "OPERATION_AUDIT_EXPORTED",
                  "OPERATION_AUDIT_PURGED")),
          Map.entry(
              "ROLE",
              List.of(
                  "MEMBERSHIP_GRANTED",
                  "MEMBERSHIP_REVOKED",
                  "ROLE_GRANTED",
                  "ROLE_CHANGED",
                  "ROLE_REVOKED",
                  "CAPABILITY_FLAGS_CHANGED",
                  "ROLE_PERMISSIONS_CHANGED",
                  "ROLE_DESCRIPTION_CHANGED",
                  "MEMBER_RANK_CHANGED",
                  "USER_ROLE_ASSIGNED",
                  "USER_ROLE_WITHDRAWN",
                  "KOMMANDO_GROUP_CREATED",
                  "KOMMANDO_GROUP_UPDATED",
                  "KOMMANDO_GROUP_DELETED",
                  "ORG_UNIT_CREATED",
                  "ORG_UNIT_UPDATED",
                  "ORG_UNIT_DEACTIVATED",
                  "ORG_UNIT_REACTIVATED",
                  "ORG_UNIT_PROFIT_ELIGIBILITY_CHANGED",
                  "ORG_UNIT_PARENT_CHANGED",
                  "USER_DELETED",
                  "USER_MERGED",
                  "ACCOUNT_DELETION_REQUESTED",
                  "ACCOUNT_DELETION_REQUEST_WITHDRAWN",
                  "ACCOUNT_DELETION_REQUEST_DECLINED",
                  "ACCOUNT_DELETION_REQUEST_EXECUTED",
                  "ACCOUNT_DELETION_KEYCLOAK_DELETE_FAILED",
                  "HANDLE_SNAPSHOTS_ANONYMISED",
                  "NAME_RETENTION_APPLIED",
                  "ERASURE_REGISTER_APPLIED",
                  "PERSONAL_DATA_EXPORTED",
                  "PERSON_SEARCH_PERFORMED",
                  "ROLE_AUDIT_EXPORTED",
                  "ROLE_AUDIT_PURGED")),
          Map.entry(
              "MARKET",
              List.of(
                  "MARKET_OFFER_RELEASED",
                  "MARKET_OFFER_DEACTIVATED",
                  "MARKET_OFFER_REDUCED",
                  "MARKET_OFFER_REMOVED",
                  "MARKET_OFFERS_ENDED_BY_PATCH",
                  "MARKET_REMARK_UPDATED",
                  "MARKET_INTEREST_REGISTERED",
                  "MARKET_INTEREST_WITHDRAWN",
                  "MARKET_REQUEST_CREATED",
                  "MARKET_REQUEST_UPDATED",
                  "MARKET_REQUEST_DEACTIVATED",
                  "MARKET_REQUEST_INTEREST_SIGNALLED",
                  "MARKET_REQUEST_INTEREST_WITHDRAWN",
                  "MARKET_CATALOGUE_REASSIGNED",
                  "MARKET_AUDIT_EXPORTED",
                  "MARKET_AUDIT_PURGED")),
          Map.entry(
              "HANGAR",
              List.of(
                  "HANGAR_SHIP_CREATED",
                  "HANGAR_SHIP_UPDATED",
                  "HANGAR_SHIP_ORG_UNIT_CHANGED",
                  "HANGAR_SHIPS_BULK_ORG_UNIT_CHANGED",
                  "HANGAR_SHIPS_BULK_ORIGIN_CHANGED",
                  "HANGAR_SHIP_DELETED",
                  "HANGAR_EMPTIED",
                  "HANGAR_SHIPS_WIPED_BY_PATCH",
                  "HANGAR_IMPORTED",
                  "HANGAR_FITTED_RESET",
                  "HANGAR_HOME_LOCATION_SET",
                  "HANGAR_LOANERS_RECONCILED",
                  "HANGAR_LOANER_VISIBILITY_CHANGED",
                  "HANGAR_LOANERS_BULK_VISIBILITY_CHANGED",
                  "HANGAR_SHIP_CATALOGUE_REASSIGNED",
                  "HANGAR_AUDIT_EXPORTED",
                  "HANGAR_AUDIT_PURGED")),
          Map.entry(
              "BLUEPRINT",
              List.of(
                  "BLUEPRINT_ADDED",
                  "BLUEPRINT_CATALOGUE_REASSIGNED",
                  "BLUEPRINT_BATCH_ADDED",
                  "BLUEPRINT_UPDATED",
                  "BLUEPRINT_REMOVED",
                  "BLUEPRINT_ALL_REMOVED",
                  "BLUEPRINT_IMPORTED",
                  "BLUEPRINT_ALIAS_APPROVED",
                  "BLUEPRINT_ALIAS_REJECTED",
                  "BLUEPRINT_ALIAS_RETARGETED",
                  "BLUEPRINT_SHARING_CHANGED",
                  "BLUEPRINT_PURGED_ALL_USERS",
                  "BLUEPRINT_DEFAULT_ADDED",
                  "BLUEPRINT_DEFAULT_REMOVED",
                  "BLUEPRINT_DEFAULTS_GRANTED",
                  "BLUEPRINT_AUDIT_EXPORTED",
                  "BLUEPRINT_AUDIT_PURGED",
                  "BLUEPRINT_PRODUCT_KEYS_UPGRADED",
                  "BLUEPRINT_PRODUCT_MERGED")),
          Map.entry(
              "CONNECTED_APPS",
              List.of(
                  "EXCHANGE_CLIENT_CREATED",
                  "EXCHANGE_CLIENT_UPDATED",
                  "EXCHANGE_CLIENT_SUSPENDED",
                  "EXCHANGE_CLIENT_ACTIVATED",
                  "EXCHANGE_SWITCH_CHANGED",
                  "BANK_EXCHANGE_SWITCH_CHANGED",
                  "JOB_ORDER_EXCHANGE_SWITCH_CHANGED",
                  "EXCHANGE_CLIENT_DISCONNECTED",
                  "EXCHANGE_INSTALLATION_DISCONNECTED",
                  "EXCHANGE_MEMBER_DEPARTED",
                  "EXCHANGE_CHANGES_UNDONE",
                  "EXCHANGE_MASS_CHANGE_CONFIRMED",
                  "EXCHANGE_BULK_UNDO_STARTED",
                  "EXCHANGE_BULK_UNDO_FINISHED",
                  "EXCHANGE_CONNECTIONS_PURGED",
                  "EXCHANGE_NAME_WITHHOLDING_CHANGED",
                  "CONNECTED_APPS_AUDIT_EXPORTED",
                  "CONNECTED_APPS_AUDIT_PURGED")),
          Map.entry(
              "SUPPLY",
              List.of(
                  "NEED_RAISED",
                  "SUPPLY_CATALOGUE_REASSIGNED",
                  "NEED_UPDATED",
                  "NEED_PAUSED",
                  "NEED_RESUMED",
                  "NEED_WITHDRAWN",
                  "NEED_FULFILLED",
                  "DONATION_PLEDGED",
                  "DONATION_RECEIVED",
                  "DONATION_DECLINED",
                  "DONATION_WITHDRAWN",
                  "DONATIONS_WITHDRAWN_BY_PATCH",
                  "DONATION_RECORDED",
                  "SUPPLY_UNIT_SETTING_CHANGED",
                  "SUPPLY_SETTINGS_CHANGED",
                  "SUPPLY_AUDIT_EXPORTED",
                  "SUPPLY_AUDIT_PURGED")),
          Map.entry(
              "PURCHASING",
              List.of(
                  "DEAL_CREATED",
                  "PURCHASING_CATALOGUE_REASSIGNED",
                  "DEAL_UPDATED",
                  "DEAL_CANCELLED",
                  "DEAL_TRANCHE_REQUESTED",
                  "DEAL_TRANCHE_FUNDED",
                  "DEAL_TRANCHE_REFUSED",
                  "DEAL_DELIVERY_RECORDED",
                  "DEAL_DELIVERY_ACCEPTED",
                  "DEAL_DELIVERY_REJECTED",
                  "DEAL_DELIVERY_CLOSED",
                  "DEAL_SETTLEMENT_RECORDED",
                  "DEAL_SETTLED",
                  "DEAL_FAILED",
                  "PARTNER_CREATED",
                  "PARTNER_UPDATED",
                  "PARTNER_BLOCKED",
                  "PARTNER_UNBLOCKED",
                  "PARTNER_ERASED",
                  "DELEGATE_APPOINTED",
                  "DELEGATE_REVOKED",
                  "DELEGATE_LIMIT_CHANGED",
                  "PURCHASING_PAUSED",
                  "PURCHASING_RESUMED",
                  "PURCHASING_SETTINGS_CHANGED",
                  "RISK_CLASSES_CHANGED",
                  "PURCHASING_AUDIT_EXPORTED",
                  "PURCHASING_AUDIT_PURGED")),
          Map.entry(
              "CATALOGUE",
              List.of(
                  "CATALOGUE_P4K_PREVIEW_ENQUEUED",
                  "CATALOGUE_P4K_APPLIED",
                  "CATALOGUE_P4K_LOANERS_SETTLED",
                  "CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN",
                  "CATALOGUE_P4K_BUILD_REAPPLIED",
                  "CATALOGUE_P4K_REVIEW_KEPT",
                  "CATALOGUE_P4K_REVIEW_HIDDEN",
                  "CATALOGUE_P4K_REVIEW_APPLIED",
                  "CATALOGUE_P4K_REVIEW_REPAIR_QUEUED",
                  "CATALOGUE_P4K_REVIEW_REPAIR_CANCELLED",
                  "CATALOGUE_P4K_REVIEW_GROUP_ASSIGNED",
                  "CATALOGUE_P4K_REVIEW_MATERIAL_ASSIGNED",
                  "CATALOGUE_P4K_REVIEW_LIFTED",
                  "CATALOGUE_CORRECTION_CREATED",
                  "CATALOGUE_CORRECTION_CHANGED",
                  "CATALOGUE_CORRECTION_LIFTED",
                  "CATALOGUE_SCMDB_READ",
                  "CATALOGUE_SCMDB_DISABLED",
                  "CATALOGUE_SCMDB_ENABLED",
                  "CATALOGUE_STARMAP_LINK_SET",
                  "CATALOGUE_STARMAP_LINK_CLEARED",
                  "CATALOGUE_STARMAP_LINK_RELEASED",
                  "CATALOGUE_STARMAP_VISIBILITY_OVERRIDDEN",
                  "CATALOGUE_STARMAP_SURFACE_TYPE_CHANGED",
                  "CATALOGUE_GAME_ITEM_OBTAINABILITY_CHANGED",
                  "CATALOGUE_STORAGE_PLACE_CREATED",
                  "CATALOGUE_STORAGE_PLACE_PROPOSAL_DISMISSED",
                  "CATALOGUE_STORAGE_PLACE_GUID_MOVED",
                  "CATALOGUE_STORAGE_PLACE_RELINKED",
                  "CATALOGUE_SHOP_LINK_SET",
                  "CATALOGUE_SHOP_LINK_CLEARED",
                  "CATALOGUE_SHOP_LINK_RELEASED",
                  "CATALOGUE_FACTION_LINK_SET",
                  "CATALOGUE_FACTION_LINK_CLEARED",
                  "CATALOGUE_FACTION_LINK_RELEASED",
                  "CATALOGUE_SYNC_REPORTS_DELETED",
                  "CATALOGUE_SYNC_RUN_FINISHED",
                  "CATALOGUE_LOANER_MATRIX_READ_REQUESTED",
                  "CATALOGUE_LOANER_TEXT_CONFIRMED",
                  "CATALOGUE_LOANER_TEXT_REMAPPED",
                  "CATALOGUE_LOANER_TEXT_IGNORED",
                  "CATALOGUE_LOANER_TEXT_UNIGNORED",
                  "CATALOGUE_LOANER_REVISION_APPLIED",
                  "CATALOGUE_LOANER_PAIR_OVERRIDE_SET",
                  "CATALOGUE_LOANER_PAIR_OVERRIDE_CLEARED",
                  "CATALOGUE_MATERIAL_CREATED",
                  "CATALOGUE_MATERIAL_UPDATED",
                  "CATALOGUE_MATERIAL_P4K_OVERRIDE_SET",
                  "CATALOGUE_MATERIAL_P4K_OVERRIDE_RELEASED",
                  "CATALOGUE_MATERIAL_DELETED",
                  "CATALOGUE_MATERIAL_SOURCELESS_VISIBILITY_CHANGED",
                  "CATALOGUE_MATERIAL_LEFTOVER_RETIRED",
                  "CATALOGUE_MATERIAL_MERGED",
                  "CATALOGUE_MATERIAL_CATEGORY_CREATED",
                  "CATALOGUE_MATERIAL_CATEGORY_UPDATED",
                  "CATALOGUE_MATERIAL_CATEGORY_DELETED",
                  "CATALOGUE_MATERIAL_ALIAS_CREATED",
                  "CATALOGUE_MATERIAL_ALIAS_UPDATED",
                  "CATALOGUE_MATERIAL_ALIAS_DELETED",
                  "CATALOGUE_MANUFACTURER_VISIBILITY_CHANGED",
                  "CATALOGUE_MANUFACTURER_WIKI_PRIMARY_CHANGED",
                  "CATALOGUE_MANUFACTURER_MERGED",
                  "CATALOGUE_SHIP_TYPE_VISIBILITY_CHANGED",
                  "CATALOGUE_SHIP_TYPE_MERGED",
                  "CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED",
                  "CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED",
                  "CATALOGUE_ITEM_MERGED",
                  "CATALOGUE_LOCATION_CREATED",
                  "CATALOGUE_LOCATION_UPDATED",
                  "CATALOGUE_LOCATION_DELETED",
                  "CATALOGUE_TERMINAL_VISIBILITY_CHANGED",
                  "CATALOGUE_TERMINAL_LOADING_DOCK_OVERRIDDEN",
                  "CATALOGUE_TERMINAL_LOADING_DOCK_OVERRIDE_CLEARED",
                  "CATALOGUE_TERMINAL_AUTO_LOAD_OVERRIDDEN",
                  "CATALOGUE_TERMINAL_AUTO_LOAD_OVERRIDE_CLEARED",
                  "CATALOGUE_CITY_LOADING_DOCK_OVERRIDDEN",
                  "CATALOGUE_CITY_LOADING_DOCK_OVERRIDE_CLEARED",
                  "CATALOGUE_OUTPOST_LOADING_DOCK_OVERRIDDEN",
                  "CATALOGUE_OUTPOST_LOADING_DOCK_OVERRIDE_CLEARED",
                  "CATALOGUE_POI_LOADING_DOCK_OVERRIDDEN",
                  "CATALOGUE_POI_LOADING_DOCK_OVERRIDE_CLEARED",
                  "CATALOGUE_SPACE_STATION_LOADING_DOCK_OVERRIDDEN",
                  "CATALOGUE_SPACE_STATION_LOADING_DOCK_OVERRIDE_CLEARED",
                  "CATALOGUE_STAR_SYSTEM_CREATED",
                  "CATALOGUE_STAR_SYSTEM_UPDATED",
                  "CATALOGUE_STAR_SYSTEM_DELETED",
                  "CATALOGUE_FREQUENCY_TYPE_CREATED",
                  "CATALOGUE_FREQUENCY_TYPE_UPDATED",
                  "CATALOGUE_FREQUENCY_TYPE_DEACTIVATED",
                  "CATALOGUE_FREQUENCY_TYPE_ACTIVATED",
                  "CATALOGUE_FREQUENCY_TYPES_REORDERED",
                  "CATALOGUE_JOB_TYPE_CREATED",
                  "CATALOGUE_JOB_TYPE_UPDATED",
                  "CATALOGUE_JOB_TYPE_DEACTIVATED",
                  "CATALOGUE_JOB_TYPE_ACTIVATED",
                  "CATALOGUE_AUDIT_EXPORTED",
                  "CATALOGUE_AUDIT_PURGED")),
          Map.entry(
              "PATCH_CHANGE",
              List.of(
                  "PATCH_CHANGE_TRIGGERED",
                  "PATCH_CHANGE_LABEL_CORRECTED",
                  "PATCH_CHANGE_PHASE_ENDED",
                  "PATCH_CHANGE_RELOCATED",
                  "HOME_LOCATION_PREFERENCE_SET",
                  "PATCH_CHANGE_AUDIT_EXPORTED",
                  "PATCH_CHANGE_AUDIT_PURGED")),
          Map.entry(
              "REPUTATION",
              List.of(
                  "REPUTATION_STANDING_SET",
                  "REPUTATION_STANDING_CLEARED",
                  "REPUTATION_SHARING_CHANGED",
                  "REPUTATION_STANDINGS_RESET_BY_PATCH",
                  "REPUTATION_AUDIT_EXPORTED",
                  "REPUTATION_AUDIT_PURGED")),
          Map.entry(
              "TRADE_ROUTE",
              List.of(
                  "SAVED_ROUTE_CREATED",
                  "SAVED_ROUTE_LABEL_CHANGED",
                  "SAVED_ROUTE_CONTENT_REPLACED",
                  "SAVED_ROUTE_DELETED",
                  "SHARED_ROUTE_CREATED",
                  "SHARED_ROUTE_REVOKED",
                  "UNIT_ROUTE_CREATED",
                  "UNIT_ROUTE_LABEL_CHANGED",
                  "UNIT_ROUTE_CONTENT_REPLACED",
                  "UNIT_ROUTE_DELETED",
                  "TRADE_ROUTE_SETTINGS_CHANGED",
                  "STOP_RATINGS_RESET",
                  "STOP_RATING_CLEANUP_FINISHED",
                  "TRADE_ROUTES_PURGED_ON_USER_DELETION",
                  "TRADE_ROUTE_AUDIT_EXPORTED",
                  "TRADE_ROUTE_AUDIT_PURGED")),
          Map.entry(
              "LOADOUT",
              List.of(
                  "LOADOUT_CREATED",
                  "LOADOUT_DELETED",
                  "LOADOUT_LABEL_CHANGED",
                  "LOADOUT_EQUIPMENT_CHANGED",
                  "LOADOUT_ACTIVE_CHANGED",
                  "LOADOUT_ACTIVE_CLEARED_BY_PATCH",
                  "LOADOUT_SHARED",
                  "LOADOUT_SHARE_ENDED",
                  "LOADOUT_REPORTS_CLOSED",
                  "LOADOUT_REPORT_CLEANUP_FINISHED",
                  "SHARING_BAN_SET",
                  "SHARING_BAN_LIFTED",
                  "LOADOUTS_PURGED_ON_USER_DELETION",
                  "LOADOUT_AUDIT_EXPORTED",
                  "LOADOUT_AUDIT_PURGED")));

  /** Reads the audit trails and the exchange registry. */
  private final AuditBackendClient auditClient;

  /**
   * Renders the paged, filterable audit-log view for one tab. Filters are bound to typed values or
   * checked against the offered options before entering the backend URI (REQ-SEC-051); unknown
   * values mean no filter.
   *
   * @param domain the selected tab (one of {@link #DOMAINS}); defaults to and falls back to {@code
   *     BANK}
   * @param from period start filter, or absent
   * @param to period end filter, or absent
   * @param actorUserId actor filter (the actor's Keycloak {@code sub}), or absent
   * @param eventType event-type filter; ignored unless it is one of the active tab's own types
   * @param clientId originating-client filter; ignored unless the filter offers it
   * @param page zero-based page index
   * @param fragment {@code "results"} to render only the results fragment; otherwise the full page
   * @param model Thymeleaf model
   * @return the {@code admin/audit-log} view name, or its {@code auditResults} fragment selector
   */
  @NotNull
  @GetMapping("/admin/audit-log")
  public String auditLog(
      @RequestParam(required = false) String domain,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @RequestParam(required = false) UUID actorUserId,
      @RequestParam(required = false) String eventType,
      @RequestParam(required = false) String clientId,
      @RequestParam(required = false, defaultValue = "0") int page,
      @RequestParam(required = false) String fragment,
      Model model) {
    String activeDomain = domain != null && DOMAINS.contains(domain) ? domain : DEFAULT_DOMAIN;
    boolean isBank = "BANK".equals(activeDomain);
    final String eventKeyPrefix = isBank ? BANK_EVENT_PREFIX : GENERIC_EVENT_PREFIX;
    final String activeEventType =
        RelayParams.oneOfOrNull(
            eventType, EVENT_TYPES_BY_DOMAIN.getOrDefault(activeDomain, List.of()));
    Map<String, String> exchangeClientNames = exchangeClientNames();
    List<String> clientIds = new ArrayList<>(CLIENT_IDS);
    clientIds.addAll(exchangeClientNames.keySet());
    clientIds.addAll(TRAILING_CLIENT_IDS);
    final String activeClientId = RelayParams.oneOfOrNull(clientId, clientIds);

    AuditBackendClient.Filter filter =
        new AuditBackendClient.Filter(
            Math.max(page, 0),
            AUDIT_PAGE_SIZE,
            from,
            to,
            actorUserId,
            activeEventType,
            activeClientId);

    if (!SectionFallback.run(
        log,
        "audit-events",
        () -> model.addAttribute("events", loadEvents(isBank, activeDomain, filter)))) {
      model.addAttribute("events", null);
      model.addAttribute("error", "admin.audit.error.load");
    }

    model.addAttribute("activeDomain", activeDomain);
    model.addAttribute("domains", DOMAINS);
    model.addAttribute("eventTypes", EVENT_TYPES_BY_DOMAIN.getOrDefault(activeDomain, List.of()));
    model.addAttribute("eventKeyPrefix", eventKeyPrefix);
    model.addAttribute("filterFrom", from);
    model.addAttribute("filterTo", to);
    model.addAttribute("filterActorUserId", actorUserId);
    model.addAttribute("filterEventType", activeEventType);
    model.addAttribute("clientIds", clientIds);
    model.addAttribute("clientNames", exchangeClientNames);
    model.addAttribute("filterClientId", activeClientId);
    model.addAttribute(
        "paginationBaseUrl",
        buildBaseUrl(activeDomain, from, to, actorUserId, activeEventType, activeClientId));
    model.addAttribute("exportEndpoint", "/api/proxy/audit/" + activeDomain + "/export");
    model.addAttribute("purgeEndpoint", "/api/proxy/audit/" + activeDomain);
    if (fragment != null && "results".equalsIgnoreCase(fragment)) {
      return "audit/admin/audit-log :: auditResults";
    }
    return "audit/admin/audit-log";
  }

  /**
   * Reads one page of the active tab's trail and adapts it to the uniform view model.
   *
   * @param isBank whether the active tab is the bank trail
   * @param activeDomain the active tab
   * @param filter the page and filter values
   * @return the adapted page, or {@code null} when the backend sent none
   */
  @Nullable
  private PageResponse<AuditRowView> loadEvents(
      boolean isBank, @NotNull String activeDomain, @NotNull AuditBackendClient.Filter filter) {
    return isBank
        ? adaptBank(auditClient.bankEvents(filter), BANK_EVENT_PREFIX)
        : adaptGeneric(auditClient.areaEvents(activeDomain, filter), GENERIC_EVENT_PREFIX);
  }

  /**
   * Adapts a page of bank audit rows into the uniform view model (subject = account number).
   *
   * @param page the bank audit page, or {@code null}
   * @param prefix the bank event-label key prefix
   * @return the adapted page, or {@code null} when the source was {@code null}
   */
  @Nullable
  private static PageResponse<AuditRowView> adaptBank(
      PageResponse<BankAuditEventDto> page, String prefix) {
    if (page == null) {
      return null;
    }
    List<AuditRowView> rows =
        page.content().stream()
            .map(e ->
                new AuditRowView(
                    e.occurredAt(),
                    e.actorHandle(),
                    prefix + e.eventType(),
                    e.accountNo() != null ? e.accountNo() : "—",
                    e.details(),
                    e.clientId()))
            .toList();
    return new PageResponse<>(
        rows, page.page(), page.size(), page.totalElements(), page.totalPages(), page.sort());
  }

  /**
   * Adapts a page of generic audit rows into the uniform view model (subject = subject label).
   *
   * @param page the generic audit page, or {@code null}
   * @param prefix the generic event-label key prefix
   * @return the adapted page, or {@code null} when the source was {@code null}
   */
  @Nullable
  private static PageResponse<AuditRowView> adaptGeneric(
      PageResponse<AuditEventDto> page, String prefix) {
    if (page == null) {
      return null;
    }
    List<AuditRowView> rows =
        page.content().stream()
            .map(e ->
                new AuditRowView(
                    e.occurredAt(),
                    e.actorHandle(),
                    prefix + e.eventType(),
                    e.subjectLabel() != null ? e.subjectLabel() : "—",
                    e.details(),
                    e.clientId()))
            .toList();
    return new PageResponse<>(
        rows, page.page(), page.size(), page.totalElements(), page.totalPages(), page.sort());
  }

  /**
   * Appends a query parameter to the pagination URL when the value is present and non-blank.
   *
   * @param uri the builder
   * @param name the parameter name
   * @param value the value, or {@code null}/blank to skip; a non-{@code String} (an {@link
   *     Instant}, a {@link UUID}) is rendered by the builder through {@code toString()}
   */
  private static void appendIfPresent(UriComponentsBuilder uri, String name, Object value) {
    if (value == null || (value instanceof String s && s.isBlank())) {
      return;
    }
    uri.queryParam(name, value);
  }

  /**
   * Builds the pagination base URL preserving the active tab + filters so paging keeps both.
   *
   * @param domain the active tab
   * @param from period start filter, or {@code null}
   * @param to period end filter, or {@code null}
   * @param actorUserId actor filter, or {@code null}
   * @param eventType event-type filter, or {@code null}
   * @param clientId originating-client filter, or {@code null}
   * @return the base URL with the domain + filter query parameters (no page/size)
   */
  private static String buildBaseUrl(
      String domain,
      Instant from,
      Instant to,
      UUID actorUserId,
      String eventType,
      String clientId) {
    UriComponentsBuilder base =
        UriComponentsBuilder.fromPath("/admin/audit-log").queryParam("domain", domain);
    appendIfPresent(base, "from", from);
    appendIfPresent(base, "to", to);
    appendIfPresent(base, "actorUserId", actorUserId);
    appendIfPresent(base, "eventType", eventType);
    appendIfPresent(base, "clientId", clientId);
    return base.toUriString();
  }

  /**
   * Reads the exchange registry's clients, so the filter offers them and both the filter and the
   * rows show their product names (REQ-XCH-010); an unreachable registry offers none.
   *
   * @return display names by client id, ordered by client id
   */
  @NotNull
  private Map<String, String> exchangeClientNames() {
    Map<String, String> names = new TreeMap<>();
    SectionFallback.run(
        log,
        "exchange-clients",
        () -> {
          List<ExchangeClientDto> clients = auditClient.exchangeClients();
          if (clients != null) {
            clients.forEach(c -> names.put(c.clientId(), c.displayName()));
          }
        });
    return names;
  }
}
