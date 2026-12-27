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

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;

/**
 * Backend {@code basetool_*} metric names, tag keys and bounded tag values of the catalogue sync
 * and import (REQ-OBS-011). The names and values are part of the dashboards and alert rules under
 * {@code monitoring/}.
 */
public final class CatalogueMetricNames {

  /**
   * Counter {@code basetool_catalogue_orphan_sweep_skipped_total} — tags {@code sweep} ({@link
   * #SWEEP_ITEM}) and {@code reason} ({@link #SWEEP_SKIP_INCOMPLETE} / {@link
   * #SWEEP_SKIP_NO_ROWS}), one per stood-down sweep.
   */
  public static final String CATALOGUE_ORPHAN_SWEEP_SKIPPED =
      "basetool.catalogue.orphan.sweep.skipped";

  /**
   * Gauge {@code basetool_uex_price_ranges} — tags {@link #TAG_SIDE} and {@link #TAG_STATE}: the
   * priced sides by what UEX's price range tells about them (REQ-TRADE-179).
   */
  public static final String PRICE_RANGES = "basetool.uex.price.ranges";

  /**
   * Counter {@code basetool_trade_price_member_reports_total} — tag {@code outcome} ({@link
   * #MEMBER_PRICE_COUNTED} or {@link #MEMBER_PRICE_OUT_OF_BOUNDS}): the prices members entered in a
   * flight other than planned (REQ-TRADE-199).
   */
  public static final String MEMBER_PRICE_REPORTS = "basetool.trade.price.member.reports";

  /** {@code outcome} of {@link #MEMBER_PRICE_REPORTS}: the price widens a range. */
  public static final String MEMBER_PRICE_COUNTED = "counted";

  /** {@code outcome} of {@link #MEMBER_PRICE_REPORTS}: too far from the last known price. */
  public static final String MEMBER_PRICE_OUT_OF_BOUNDS = "out_of_bounds";

  /** Tag of the side of a price: {@code buy} or {@code sell}, as the member sees it. */
  public static final String TAG_SIDE = "side";

  /**
   * Untagged counter of items whose SC Wiki {@code class} or P4K {@code itemClass} is no {@link
   * ShipComponentClass} (REQ-OBS-023).
   */
  public static final String CATALOGUE_ITEM_CLASS_UNKNOWN = "basetool.catalogue.item.class.unknown";

  /**
   * Untagged counter of matched items whose raw P4K grade lies outside 1 to 4 (REQ-OBS-023), one
   * per item and APPLY.
   */
  public static final String CATALOGUE_ITEM_GRADE_UNKNOWN = "basetool.catalogue.item.grade.unknown";

  /**
   * Gauge {@code basetool_catalogue_items_with_stats} — tag {@code source} ({@link
   * GameItemStatSource#name()}): the game items with a stored blueprint stat base value per source
   * (REQ-OBS-023).
   */
  public static final String CATALOGUE_ITEMS_WITH_STATS = "basetool.catalogue.items.with.stats";

  /**
   * Untagged gauge {@code basetool_catalogue_weapons_with_fire_modes}: the game items with a stored
   * base value per fire mode and ammunition (REQ-P4K-030, REQ-OBS-023).
   */
  public static final String CATALOGUE_WEAPONS_WITH_FIRE_MODES =
      "basetool.catalogue.weapons.with.fire.modes";

  /**
   * Untagged gauge {@code basetool_catalogue_weapons_several_fire_modes}: the ship guns with more
   * than one fire mode, of which the loadout calculator counts the first (REQ-LCALC-004,
   * REQ-OBS-030).
   */
  public static final String CATALOGUE_WEAPONS_SEVERAL_FIRE_MODES =
      "basetool.catalogue.weapons.several.fire.modes";

  /**
   * Untagged gauge {@code basetool_catalogue_items_with_facts}: the game items with a stored item
   * fact (REQ-P4K-111, REQ-OBS-023).
   */
  public static final String CATALOGUE_ITEMS_WITH_FACTS = "basetool.catalogue.items.with.facts";

  /**
   * Untagged gauge {@code basetool_catalogue_items_with_ports}: the game items with a stored port
   * definition (REQ-P4K-112, REQ-OBS-023).
   */
  public static final String CATALOGUE_ITEMS_WITH_PORTS = "basetool.catalogue.items.with.ports";

  /**
   * Gauge {@code basetool_catalogue_weapon_projectile_modes} — tag {@code flight_distance} ({@link
   * #FLIGHT_DISTANCE_STATED} or {@link #FLIGHT_DISTANCE_UNSTATED}): the fire-mode entries stating a
   * projectile's damage, by whether they state its flight distance (REQ-P4K-030, REQ-OBS-023).
   */
  public static final String CATALOGUE_WEAPON_PROJECTILE_MODES =
      "basetool.catalogue.weapon.projectile.modes";

  /** Tag {@code flight_distance} of {@link #CATALOGUE_WEAPON_PROJECTILE_MODES}. */
  public static final String TAG_FLIGHT_DISTANCE = "flight_distance";

  /** The {@link #TAG_FLIGHT_DISTANCE} value of the entries with a flight distance. */
  public static final String FLIGHT_DISTANCE_STATED = "stated";

  /** The {@link #TAG_FLIGHT_DISTANCE} value of the entries without a flight distance. */
  public static final String FLIGHT_DISTANCE_UNSTATED = "unstated";

  /**
   * Untagged gauge {@code basetool_catalogue_items_unobtainable}: the game items an admin hid as
   * not obtainable in the game (REQ-P4K-048).
   */
  public static final String CATALOGUE_ITEMS_UNOBTAINABLE = "basetool.catalogue.items.unobtainable";

  /**
   * Untagged gauge {@code basetool_catalogue_concept_overrides_contradicted}: the ship types whose
   * concept-ship override forces a verdict their sources do not give (REQ-P4K-081).
   */
  public static final String CATALOGUE_CONCEPT_OVERRIDES_CONTRADICTED =
      "basetool.catalogue.concept.overrides.contradicted";

  /**
   * Untagged gauge {@code basetool_catalogue_storage_place_proposals_open}: the storage-place
   * proposals no admin has confirmed or dismissed yet (REQ-P4K-086).
   */
  public static final String CATALOGUE_STORAGE_PLACE_PROPOSALS_OPEN =
      "basetool.catalogue.storage.place.proposals.open";

  /**
   * Gauge {@code basetool_catalogue_uex_places_unconfirmed} — tag {@code state} ({@link
   * #UEX_PLACE_PROPOSED} or {@link #UEX_PLACE_WAITING}): the live UEX cities and space stations
   * without a storage place whose proposal was not dismissed (REQ-P4K-086).
   */
  public static final String CATALOGUE_UEX_PLACES_UNCONFIRMED =
      "basetool.catalogue.uex.places.unconfirmed";

  /** Tag of {@link #CATALOGUE_UEX_PLACES_UNCONFIRMED}: what the place waits for. */
  public static final String TAG_STATE = "state";

  /** {@code state} of {@link #CATALOGUE_UEX_PLACES_UNCONFIRMED}: an open proposal stands for it. */
  public static final String UEX_PLACE_PROPOSED = "proposed";

  /**
   * {@code state} of {@link #CATALOGUE_UEX_PLACES_UNCONFIRMED}: it links to no starmap object, or
   * to one that is retired or hidden by an admin.
   */
  public static final String UEX_PLACE_WAITING = "waiting";

  /**
   * Gauge {@code basetool_catalogue_uex_place_unconfirmed_oldest_age_seconds}: how long the longest
   * waiting of the {@link #CATALOGUE_UEX_PLACES_UNCONFIRMED} places is without a storage place, 0
   * while there is none (REQ-P4K-086).
   */
  public static final String CATALOGUE_UEX_PLACE_UNCONFIRMED_OLDEST_AGE =
      "basetool.catalogue.uex.place.unconfirmed.oldest.age";

  /**
   * Gauge {@code basetool_loaner_matrix_flags} — tag {@code kind}: the states of the loaner matrix
   * the page „Loaner-Matrix" flags, such as {@link #LOANER_FLAG_MAPPING_RESTING} (REQ-HANGAR-027).
   */
  public static final String LOANER_MATRIX_FLAGS = "basetool.loaner.matrix.flags";

  /**
   * Gauge {@code basetool_loaner_matrix_revision_waiting_age_seconds} — tag {@code reason} ({@code
   * open_texts} or {@code row_threshold}): how long the waiting loaner matrix revision has waited
   * since its first read, 0 while none waits (REQ-HANGAR-033).
   */
  public static final String LOANER_MATRIX_REVISION_WAITING_AGE =
      "basetool.loaner.matrix.revision.waiting.age";

  /**
   * Gauge {@code basetool_loaner_matrix_open_texts}: the waiting revision's texts that are neither
   * confirmed nor ignored, 0 while none waits (REQ-HANGAR-033).
   */
  public static final String LOANER_MATRIX_OPEN_TEXTS = "basetool.loaner.matrix.open.texts";

  /** {@code kind} of {@link #LOANER_MATRIX_FLAGS}: the confirmed loaner texts that rest. */
  public static final String LOANER_FLAG_MAPPING_RESTING = "mapping_resting";

  /**
   * {@code kind} of {@link #LOANER_MATRIX_FLAGS}: the pairs in force on the tab „Paare" that rest,
   * their loaner no flight-ready game type or their granting type no concept ship (REQ-HANGAR-038).
   */
  public static final String LOANER_FLAG_PAIR_RESTING = "pair_resting";

  /**
   * {@code kind} of {@link #LOANER_MATRIX_FLAGS}: the pair overrides set to grant that the applied
   * revision names by now, „Artikel deckt ab" (REQ-HANGAR-038).
   */
  public static final String LOANER_FLAG_OVERRIDE_COVERED = "override_covered";

  /**
   * {@code kind} of {@link #LOANER_MATRIX_FLAGS}: the pair overrides set not to grant that the
   * applied or the waiting revision no longer names, „Greift nicht mehr" (REQ-HANGAR-038).
   */
  public static final String LOANER_FLAG_OVERRIDE_NO_LONGER_APPLIES = "override_no_longer_applies";

  /** Counter {@code basetool_sync_events_total} — tags {@code source}, {@code event_type}. */
  public static final String SYNC_EVENTS = "basetool.sync.events";

  /**
   * Counter {@code basetool_external_fetch_errors_total} — tags {@code source} ({@link #SOURCE_UEX}
   * / {@link #SOURCE_SCWIKI} / {@link #SOURCE_RSI} / {@link #SOURCE_SCMDB}) and {@code reason}
   * ({@link #REASON_FETCH} / {@link #REASON_CENSUS} / {@link #REASON_RESHAPED}). Incremented for
   * upstream fetch/parse errors, incomplete page walks and reshaped articles (REQ-OBS-011).
   */
  public static final String EXTERNAL_FETCH_ERRORS = "basetool.external.fetch.errors";

  /**
   * Counter {@code basetool_external_fetch_retries_total} — tag {@code source} ({@link
   * #SOURCE_UEX}): one per repeated read after a failure in transit (REQ-DATA-052, REQ-OBS-011).
   */
  public static final String EXTERNAL_FETCH_RETRIES = "basetool.external.fetch.retries";

  /** Gauge {@code basetool_p4k_import_job_pending_count} — tag {@code status}. */
  public static final String P4K_IMPORT_JOB_PENDING = "basetool.p4k.import.job.pending.count";

  /** Gauge {@code basetool_p4k_import_job_pending_oldest_age_seconds}. */
  public static final String P4K_IMPORT_JOB_PENDING_OLDEST_AGE =
      "basetool.p4k.import.job.pending.oldest.age";

  /**
   * Counter {@code basetool_p4k_import_jobs_total} — tags {@code outcome} ({@link
   * MetricNames#OUTCOME_SUCCEEDED} / {@link MetricNames#OUTCOME_FAILED}) and {@code kind} ({@link
   * MetricNames#TAG_KIND}). Bumped at each terminal transition so a reliably-failing import
   * surfaces as failures rather than an innocuous-looking empty pending queue.
   */
  public static final String P4K_IMPORT_JOBS = "basetool.p4k.import.jobs";

  /**
   * Counter {@code basetool_p4k_import_rejected_total} — tag {@code reason}, the bounded {@link
   * P4kRejectionReason#tagValue()} (REQ-P4K-001, REQ-OBS-022).
   */
  public static final String P4K_IMPORT_REJECTED = "basetool.p4k.import.rejected";

  /**
   * Timer {@code basetool_p4k_apply_duration_seconds} — tag {@code outcome} ({@link
   * MetricNames#OUTCOME_SUCCEEDED} / {@link MetricNames#OUTCOME_FAILED}): how long a P4K APPLY's
   * transaction ran, from its start to its commit or rollback (REQ-OBS-022).
   */
  public static final String P4K_APPLY_DURATION = "basetool.p4k.apply.duration";

  /**
   * Counter {@code basetool_p4k_loaner_settlements_total} — tags {@code source} ({@link
   * #SETTLED_BY_APPLY} / {@link #SETTLED_BY_REPAIR}) and {@code outcome} ({@link
   * MetricNames#OUTCOME_SUCCEEDED} / {@link MetricNames#OUTCOME_FAILED}): the settlements of the
   * concept marks and loaners a P4K APPLY left for after its commit (REQ-HANGAR-036); the repair
   * run counts only a settlement that found marks pending.
   */
  public static final String P4K_LOANER_SETTLEMENTS = "basetool.p4k.loaner.settlements";

  /** The {@code source} of the settlement an APPLY runs right after its commit. */
  public static final String SETTLED_BY_APPLY = "apply";

  /** The {@code source} of a settlement the daily loaner repair run makes up for. */
  public static final String SETTLED_BY_REPAIR = "repair";

  /** Tag key: the external-sync source system ({@code SyncSourceSystem#name()}). */
  public static final String TAG_SOURCE = "source";

  /**
   * Tag key: the catalogue whose orphan sweep stood down, on {@link
   * #CATALOGUE_ORPHAN_SWEEP_SKIPPED} ({@code item} / {@code vehicle} / {@code commodity} / {@code
   * blueprint} / {@code manufacturer}). Bounded literal set, mirroring {@link
   * MetricNames#TAG_STEP}.
   */
  public static final String TAG_SWEEP = "sweep";

  /** Catalogue identity of the cross-kind game-item sweep, on {@link #TAG_SWEEP}. */
  public static final String SWEEP_ITEM = "item";

  /** Orphan-sweep stand-down: at least one kind pass came back an incomplete census. */
  public static final String SWEEP_SKIP_INCOMPLETE = "incomplete";

  /** Orphan-sweep stand-down: the run ended up with no rows at all, so a sweep would wipe. */
  public static final String SWEEP_SKIP_NO_ROWS = "no_rows";

  /**
   * {@link MetricNames#TAG_REASON} value on {@link #EXTERNAL_FETCH_ERRORS}: a transport, decode or
   * envelope failure.
   */
  public static final String REASON_FETCH = "fetch";

  /**
   * {@link MetricNames#TAG_REASON} value on {@link #EXTERNAL_FETCH_ERRORS}: a page walk whose
   * census could not be vouched for.
   */
  public static final String REASON_CENSUS = "census";

  /**
   * {@link MetricNames#TAG_REASON} value on {@link #EXTERNAL_FETCH_ERRORS}: an RSI article body of
   * another shape than the loaner matrix read accepts (REQ-HANGAR-022).
   */
  public static final String REASON_RESHAPED = "reshaped";

  /** {@code source} value for the UEX API client ({@link #EXTERNAL_FETCH_ERRORS}). */
  public static final String SOURCE_UEX = "uex";

  /** {@code source} value for the Star Citizen Wiki client ({@link #EXTERNAL_FETCH_ERRORS}). */
  public static final String SOURCE_SCWIKI = "scwiki";

  /** {@code source} value for the RSI loaner article client ({@link #EXTERNAL_FETCH_ERRORS}). */
  public static final String SOURCE_RSI = "rsi";

  /** {@code source} value for the scmdb correction client ({@link #EXTERNAL_FETCH_ERRORS}). */
  public static final String SOURCE_SCMDB = "scmdb";

  /** Counter of durable catalogue attempts, tagged by source, aggregate and status. */
  public static final String CATALOGUE_ATTEMPTS = "basetool.catalogue.attempts";

  /** Gauge identifying catalogue attempts active in this process. */
  public static final String CATALOGUE_ATTEMPT_ACTIVE = "basetool.catalogue.attempt.active";

  /** Gauge of the current attempt outcome, tagged by source, aggregate and status. */
  public static final String CATALOGUE_ATTEMPT_STATUS = "basetool.catalogue.attempt.status";

  /** Gauge of the newest attempt start, in epoch seconds. */
  public static final String CATALOGUE_ATTEMPT_STARTED =
      "basetool.catalogue.attempt.started.timestamp.seconds";

  /** Gauge of the newest completely applied attempt, in epoch seconds. */
  public static final String CATALOGUE_ATTEMPT_LAST_COMPLETE =
      "basetool.catalogue.attempt.last.complete.timestamp.seconds";

  /** Tag naming the bounded independently applied catalogue slice. */
  public static final String TAG_AGGREGATE = "aggregate";

  /** Gauge {@code basetool_p4k_import_due}: {@code 1} while a P4K import is due (REQ-OBS-022). */
  public static final String P4K_IMPORT_DUE = "basetool.p4k.import.due";

  /**
   * Gauge {@code basetool_p4k_import_last_run_rows} — tags {@code kind} and {@code outcome}: the
   * last APPLY run's rows per kind and outcome (REQ-OBS-022).
   */
  public static final String P4K_IMPORT_LAST_RUN_ROWS = "basetool.p4k.import.last.run.rows";

  /** Gauge {@code basetool_p4k_import_last_run_unknown_grades} (REQ-OBS-022). */
  public static final String P4K_IMPORT_LAST_RUN_UNKNOWN_GRADES =
      "basetool.p4k.import.last.run.unknown.grades";

  /**
   * Gauge {@code basetool_catalogue_port_types_unknown}: the port types of the last run's loadouts
   * on neither list of REQ-LOADOUT-029 (REQ-OBS-030).
   */
  public static final String CATALOGUE_PORT_TYPES_UNKNOWN = "basetool.catalogue.port.types.unknown";

  /** Gauge {@code basetool_p4k_import_last_run_unknown_classes} (REQ-OBS-022). */
  public static final String P4K_IMPORT_LAST_RUN_UNKNOWN_CLASSES =
      "basetool.p4k.import.last.run.unknown.classes";

  /**
   * Gauge {@code basetool_p4k_import_last_run_item_class_null_ratio}: the last run's share of items
   * without {@code itemClass}, 0 to 1 (REQ-OBS-022).
   */
  public static final String P4K_IMPORT_LAST_RUN_ITEM_CLASS_NULL_RATIO =
      "basetool.p4k.import.last.run.item.class.null.ratio";

  /**
   * Gauge {@code basetool_p4k_import_last_run_item_class_null_ratio_change}: the last run's share
   * minus the previous run's (REQ-OBS-022).
   */
  public static final String P4K_IMPORT_LAST_RUN_ITEM_CLASS_NULL_RATIO_CHANGE =
      "basetool.p4k.import.last.run.item.class.null.ratio.change";

  /**
   * Gauge {@code basetool_p4k_import_last_run_pledge_dataset_held}: {@code 1} when the mass guard
   * held the pledge dataset in the last APPLY run, else {@code 0} (REQ-OBS-022, REQ-P4K-087).
   */
  public static final String P4K_IMPORT_LAST_RUN_PLEDGE_DATASET_HELD =
      "basetool.p4k.import.last.run.pledge.dataset.held";

  /**
   * Gauge {@code basetool_p4k_catalogue_stamped_rows} — tag {@code kind}: the rows a sweep stamped
   * as gone (REQ-OBS-022).
   */
  public static final String P4K_CATALOGUE_STAMPED_ROWS = "basetool.p4k.catalogue.stamped.rows";

  /** Gauge {@code basetool_p4k_review_cases_open} — tag {@code kind} (REQ-OBS-022). */
  public static final String P4K_REVIEW_CASES_OPEN = "basetool.p4k.review.cases.open";

  /** Gauge {@code basetool_p4k_review_case_open_oldest_age_seconds} (REQ-OBS-022). */
  public static final String P4K_REVIEW_CASE_OPEN_OLDEST_AGE =
      "basetool.p4k.review.case.open.oldest.age";

  /**
   * Gauge {@code basetool_p4k_corrections_live} — tag {@code source}: the live corrections of P4K
   * values per source, {@code CURATOR} or {@code SCMDB} (REQ-OBS-022, REQ-P4K-091).
   */
  public static final String P4K_CORRECTIONS_LIVE = "basetool.p4k.corrections.live";

  /**
   * Gauge {@code basetool_p4k_scmdb_last_success_timestamp_seconds}: when the scmdb set was last
   * read completely, 0 before the first read (REQ-OBS-022, REQ-P4K-097).
   */
  public static final String P4K_SCMDB_LAST_SUCCESS =
      "basetool.p4k.scmdb.last.success.timestamp.seconds";

  /**
   * Gauge {@code basetool_p4k_scmdb_mismatch_since_timestamp_seconds}: since when the applied scmdb
   * set is not the one of the LIVE build, 0 while it is (REQ-OBS-022, REQ-P4K-097).
   */
  public static final String P4K_SCMDB_MISMATCH_SINCE =
      "basetool.p4k.scmdb.mismatch.since.timestamp.seconds";

  /**
   * Gauge {@code basetool_p4k_scmdb_entries} — tag {@code section}: the entries of the applied
   * scmdb set per section (REQ-OBS-022, REQ-P4K-097).
   */
  public static final String P4K_SCMDB_ENTRIES = "basetool.p4k.scmdb.entries";

  /**
   * Gauge {@code basetool_p4k_scmdb_disabled}: the scmdb addresses a curator disabled (REQ-OBS-022,
   * REQ-P4K-099).
   */
  public static final String P4K_SCMDB_DISABLED = "basetool.p4k.scmdb.disabled";

  /** Tag naming an scmdb section on {@link #P4K_SCMDB_ENTRIES}. */
  public static final String TAG_SECTION = "section";

  private CatalogueMetricNames() {}
}
