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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

/**
 * Backend {@code basetool_*} metric names of the loadout module (REQ-OBS-030, REQ-LOADOUT-053). The
 * names are part of the dashboards under {@code monitoring/}.
 */
public final class LoadoutMetricNames {

  /** Gauge {@code basetool_loadouts{state}} — the stored loadouts in one state. */
  public static final String LOADOUTS = "basetool.loadouts";

  /**
   * Histogram {@code basetool_loadout_calculation_seconds{outcome}} — how long a calculation takes,
   * by {@link LoadoutCalculationOutcome}.
   */
  public static final String CALCULATION = "basetool.loadout.calculation";

  /**
   * Gauge {@code basetool_loadout_status_recheck_oldest_age_seconds} — the age of the oldest
   * catalogue change whose loadouts wait to be compared once more, {@code 0} when none waits.
   */
  public static final String STATUS_RECHECK_OLDEST_AGE =
      "basetool.loadout.status.recheck.oldest.age";

  /** Tag key of {@link #LOADOUTS} and {@link #REPORTS}: a bounded enumeration of states. */
  public static final String TAG_STATE = "state";

  /** The state label that counts every stored loadout. */
  public static final String STATE_TOTAL = "total";

  /** The state label that counts the loadouts marked active. */
  public static final String STATE_ACTIVE = "active";

  /** Value of {@link #TAG_STATE}: the loadouts their owners share by code. */
  public static final String STATE_SHARED = "shared";

  /** The state label that counts the loadouts with an entry or a paint that no longer holds. */
  public static final String STATE_STALE = "stale";

  /** The state label that counts the loadouts whose ship type carries none at present. */
  public static final String STATE_DORMANT = "dormant";

  /**
   * Gauge {@code basetool_loadout_reports{kind,state}} — the stored reports by {@link
   * LoadoutReportKind} and by whether they are open.
   */
  public static final String REPORTS = "basetool.loadout.reports";

  /**
   * Gauge {@code basetool_loadout_report_oldest_open_seconds} — the age of the oldest open report,
   * {@code 0} without one.
   */
  public static final String OLDEST_REPORT = "basetool.loadout.report.oldest.open";

  /**
   * Gauge {@code basetool_loadout_disputed_values} — the values three members reported alike, for
   * the current Build and formula version.
   */
  public static final String DISPUTED_VALUES = "basetool.loadout.disputed.values";

  /** Tag key of {@link #REPORTS}: what the reports are about. */
  public static final String TAG_KIND = "kind";

  /** Value of {@link #TAG_STATE} on {@link #REPORTS}: not closed. */
  public static final String OPEN = "open";

  /** Value of {@link #TAG_STATE} on {@link #REPORTS}: closed and still kept. */
  public static final String CLOSED = "closed";

  private LoadoutMetricNames() {}
}
