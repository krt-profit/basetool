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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

/**
 * Backend {@code basetool_*} metric names of the sharing module (REQ-OBS-030). The names are part
 * of the dashboards under {@code monitoring/}.
 */
public final class SharingMetricNames {

  /** Counter {@code basetool_share_code_lookups_total{outcome}}: lookups of share codes. */
  public static final String LOOKUPS = "basetool.share.code.lookups";

  /** Gauge {@code basetool_sharing_bans}: the members banned from sharing. */
  public static final String BANS = "basetool.sharing.bans";

  /** Tag key of {@link #LOOKUPS}: a bounded enumeration of outcomes. */
  public static final String TAG_OUTCOME = "outcome";

  private SharingMetricNames() {}
}
