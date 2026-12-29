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

package de.greluc.krt.profit.basetool.backend.platform.api;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * The closed set of backend {@code @Scheduled} batch jobs that report health through {@link
 * TaskMetrics}.
 *
 * <p>Each {@link #label()} is the bounded, PII-free value of the job tag on the {@code
 * basetool_scheduled_job_*} meters (REQ-OBS-006, REQ-OBS-011).
 */
@RequiredArgsConstructor
public enum ScheduledJob {

  /** The 5-minute Keycloak directory mirror ({@code UserSyncTask#syncUsers}). */
  USER_SYNC("user_sync"),

  /**
   * The daily notification retention purge, read and unread ({@code NotificationRetentionTask}).
   */
  NOTIFICATION_RETENTION("notification_retention"),

  /**
   * The one-minute producer of the time-based notices, such as mission reminders ({@code
   * NotificationTimedTask}, REQ-NOTIF-026).
   */
  NOTIFICATION_TIMED("notification_timed"),

  /**
   * The daily purge of registrations refused past the retention window ({@code
   * RejectedRegistrationRetentionTask}, REQ-SEC-057).
   */
  REJECTED_REGISTRATION_RETENTION("rejected_registration_retention"),

  /**
   * The daily retention sweep over the activity and bank audit trails ({@code AuditRetentionTask},
   * REQ-AUDIT-006).
   */
  AUDIT_RETENTION("audit_retention"),

  /** The hourly default-blueprint back-fill ({@code DefaultBlueprintProvisioningTask}). */
  DEFAULT_BLUEPRINT_PROVISIONING("default_blueprint_provisioning"),

  /** The hourly bank ledger-integrity sweep ({@code BankLedgerIntegrityTask}). */
  BANK_LEDGER_INTEGRITY("bank_ledger_integrity"),

  /**
   * The job-order integrity sweep ({@code JobOrderIntegrityTask}) — detects ordered-item lines
   * whose blueprint drifted away from the ordered item after an SC-Wiki re-sync (REQ-ORDERS-033).
   */
  JOB_ORDER_INTEGRITY("job_order_integrity"),

  /** The ~daily UEX catalogue sync ({@code UexScheduler}), without the commodity prices. */
  UEX_SYNC("uex_sync"),

  /**
   * The hourly UEX commodity price sync ({@code UexCommodityPriceScheduler}, REQ-TRADE-002); its
   * items are the stored price rows.
   */
  UEX_PRICE_SYNC("uex_price_sync"),

  /**
   * The read of UEX's price ranges every six hours ({@code UexPriceRangeScheduler}, REQ-TRADE-198);
   * its items are the price rows whose range it stored.
   */
  UEX_PRICE_RANGE_SYNC("uex_price_range_sync"),

  /**
   * The daily UEX jump-point sync ({@code UexTravelDataScheduler}, REQ-TRADE-028); its items are
   * the edges of the system graph.
   */
  UEX_JUMP_POINT_SYNC("uex_jump_point_sync"),

  /**
   * The daily UEX orbit-distance sync ({@code UexTravelDataScheduler}, REQ-TRADE-010); its items
   * are the stored distances.
   */
  UEX_DISTANCE_SYNC("uex_distance_sync"),

  /**
   * The daily deletion of stop ratings past their age or patch (REQ-TRADE-123); its items are the
   * deleted reports.
   */
  STOP_RATING_CLEANUP("stop_rating_cleanup"),

  /**
   * The daily cleanup of trade flights (REQ-TRADE-154); its items are the ended flights, the
   * deleted history entries and the mission routes that forgot a ship.
   */
  TRADEROUTE_FLIGHT_CLEANUP("traderoute_flight_cleanup"),

  /** The ~daily Star Citizen wiki sync ({@code ScWikiScheduler}). */
  SCWIKI_SYNC("scwiki_sync"),

  /**
   * The weekly read of the RSI loaner article ({@code LoanerMatrixScheduler}); an admin's "read
   * now" records under the same job (REQ-HANGAR-024, REQ-HANGAR-025).
   */
  LOANER_MATRIX_SYNC("loaner_matrix_sync"),

  /**
   * The daily loaner repair run ({@code LoanerRepairTask}, REQ-HANGAR-036); its items are the
   * members it checked.
   */
  LOANER_RECONCILE("loaner_reconcile"),

  /**
   * The repeat of the loadout status rechecks that failed or never ran after a catalogue change
   * ({@code LoadoutStatusRecheckTask}, REQ-LXCH-003); its items are the rechecks settled.
   */
  LOADOUT_STATUS_RECHECK("loadout_status_recheck"),

  /**
   * The 60-second approval/work-queue depth sampler ({@code BusinessMetricsCollector#refresh}).
   * Wrapped so a wedged sampler surfaces (its {@code last_success} freezes) rather than silently
   * feeding every {@code *ApprovalOverdue} alert stale queue gauges.
   */
  BUSINESS_METRICS("business_metrics"),

  /**
   * The 60-second reconcile of the exchange registry's Redis mirror ({@code
   * ExchangeRegistryReconcileTask}, REQ-XCH-003).
   */
  EXCHANGE_REGISTRY_RECONCILE("exchange_registry_reconcile"),

  /**
   * The nightly purge of the exchange change feed's and write journal's entries past their
   * retention ({@code ExchangeChangeRetentionTask}, REQ-XCH-013, REQ-XCH-022).
   */
  EXCHANGE_CHANGE_RETENTION("exchange_change_retention"),

  /**
   * The nightly deletion of disconnected exchange installations and client revocations past their
   * retention ({@code ExchangeConnectionRetentionTask}, REQ-XCH-035).
   */
  EXCHANGE_CONNECTION_RETENTION("exchange_connection_retention"),
  /**
   * The catalogue snapshot build every fifteen minutes while no catalogue sync holds the lock
   * ({@code ExchangeCatalogSnapshotScheduler}, REQ-CATX-006); its items are the domains that got a
   * new version.
   */
  EXCHANGE_CATALOG_SNAPSHOT_BUILD("exchange_catalog_snapshot_build"),

  /**
   * The nightly purge of the catalogue snapshot versions superseded more than seven days ago
   * ({@code ExchangeCatalogRetentionTask}, REQ-CATX-007).
   */
  EXCHANGE_CATALOG_SNAPSHOT_RETENTION("exchange_catalog_snapshot_retention"),

  /**
   * The daily removal of names and free texts past the three-year retention ({@code
   * NameRetentionTask}, REQ-DATA-047).
   */
  NAME_RETENTION("name_retention"),

  /**
   * The daily pass that keeps the erasure register's deletions in force and lets its entries expire
   * ({@code ErasureRegisterTask}, REQ-DATA-048).
   */
  ERASURE_REGISTER("erasure_register"),

  /**
   * The recomputation of marked job orders' exchange fingerprints every few seconds ({@code
   * JobOrderFingerprintTask}, REQ-OXCH-003); its items are the orders recomputed.
   */
  JOB_ORDER_EXCHANGE_FINGERPRINT("job_order_exchange_fingerprint"),

  /**
   * The nightly run that ages closed job orders out of the exchange's client set and clears their
   * creators ({@code JobOrderWindowTask}, REQ-OXCH-003, REQ-OXCH-010); its items are the orders
   * aged out.
   */
  JOB_ORDER_EXCHANGE_WINDOW("job_order_exchange_window"),

  /**
   * The daily deletion of the reports about loadouts closed long ago ({@code
   * LoadoutReportRetentionTask}, REQ-LOADOUT-049); its items are the reports deleted.
   */
  LOADOUT_REPORT_CLEANUP("loadout_report_cleanup"),

  /**
   * An admin's bulk undo of one exchange client ({@code ExchangeBulkUndoRunner}, REQ-XCH-034); run
   * on demand, never scheduled, so it publishes no enabled gauge.
   */
  EXCHANGE_BULK_UNDO("exchange_bulk_undo"),

  /**
   * A read of scmdb's correction set ({@code ScmdbSync}, REQ-P4K-097) before each APPLY and on a
   * curator's trigger; run on demand, never scheduled, so it publishes no enabled gauge.
   */
  SCMDB_SYNC("scmdb_sync");

  /** The fixed, snake-case Prometheus tag value for this job. */
  private final @NotNull String label;

  /**
   * The bounded {@code job} tag value for this job on the {@code basetool_scheduled_job_*} meters.
   *
   * @return the fixed, snake-case, PII-free tag value
   */
  public @NotNull String label() {
    return label;
  }
}
