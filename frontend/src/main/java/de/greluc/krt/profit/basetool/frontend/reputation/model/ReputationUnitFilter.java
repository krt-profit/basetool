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

package de.greluc.krt.profit.basetool.frontend.reputation.model;

import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The filter of the unit reputation overview as the page sent it (REQ-REP-007).
 *
 * @param search a fragment of a faction's, scope's, standing's or holder's name, stripped; empty
 *     for none
 * @param factionId the faction to keep, or {@code null} for every faction
 * @param scopeId the scope to keep, or {@code null} for every scope
 * @param minStandingId the lowest standing to keep on the scope's ladder, or {@code null} for every
 *     standing; never set without a scope
 */
public record ReputationUnitFilter(
    @NotNull String search,
    @Nullable UUID factionId,
    @Nullable UUID scopeId,
    @Nullable UUID minStandingId) {

  /** The filter that keeps every row. */
  public static final ReputationUnitFilter NONE = new ReputationUnitFilter("", null, null, null);

  /**
   * Reads the query values; a value that is no id reads as no filter, and a minimum standing
   * without a scope is dropped.
   *
   * @param search the search box's value, or {@code null}
   * @param faction the faction filter's value, or {@code null}
   * @param scope the scope filter's value, or {@code null}
   * @param min the minimum-standing filter's value, or {@code null}
   * @return the filter
   */
  public static @NotNull ReputationUnitFilter parse(
      @Nullable String search,
      @Nullable String faction,
      @Nullable String scope,
      @Nullable String min) {
    UUID scopeId = id(scope);
    return new ReputationUnitFilter(
        search == null ? "" : search.strip(),
        id(faction),
        scopeId,
        scopeId == null ? null : id(min));
  }

  /**
   * Returns the search, lower-cased for matching.
   *
   * @return the lower-cased search, empty for none
   */
  @NotNull
  String needle() {
    return search.toLowerCase(Locale.ROOT);
  }

  /**
   * Tells whether anything narrows the rows.
   *
   * @return {@code true} when a search or a filter is set
   */
  public boolean narrowed() {
    return !search.isEmpty() || factionId != null || scopeId != null || minStandingId != null;
  }

  /**
   * Reads one query value as an id.
   *
   * @param value the value, or {@code null}
   * @return the id, or {@code null} when the value is blank or no id
   */
  private static @Nullable UUID id(@Nullable String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return UUID.fromString(value.strip());
    } catch (IllegalArgumentException _) {
      return null;
    }
  }
}
