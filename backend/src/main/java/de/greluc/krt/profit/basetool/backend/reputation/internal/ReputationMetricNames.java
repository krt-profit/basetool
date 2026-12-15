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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

/**
 * Backend {@code basetool_*} metric names of the reputation module (REQ-OBS-011, REQ-REP-005). The
 * names are part of the dashboards under {@code monitoring/}.
 */
public final class ReputationMetricNames {

  /**
   * Gauge {@code basetool_reputation_standings}, no labels — the standings members have recorded.
   */
  public static final String STANDINGS = "basetool.reputation.standings";

  /**
   * Gauge {@code basetool_reputation_sharing_members}, no labels — the members who show their
   * standings to every org unit (REQ-REP-008).
   */
  public static final String SHARING_MEMBERS = "basetool.reputation.sharing.members";

  private ReputationMetricNames() {}
}
