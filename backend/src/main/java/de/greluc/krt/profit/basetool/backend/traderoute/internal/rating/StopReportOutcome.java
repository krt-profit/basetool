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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** What came of a member's report about a stop. */
@RequiredArgsConstructor
@Getter
public enum StopReportOutcome {

  /** It was stored, new or in place of the one of the same day. */
  STORED("stored"),
  /** The member's budget was spent. */
  BUDGET("budget");

  /** The value of the {@code outcome} label. */
  private final String label;
}
