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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** What one domain's snapshot build did, the {@code outcome} tag of its counter (REQ-CATX-012). */
@Getter
@RequiredArgsConstructor
public enum ExchangeCatalogBuildOutcome {

  /** At least one variant got a new version. */
  NEW_VERSION("new_version"),

  /** Both variants' content equals their current version. */
  UNCHANGED("unchanged"),

  /** The build failed and was rolled back. */
  FAILED("failed");

  /** The bounded metric tag value. */
  @NotNull private final String tag;
}
