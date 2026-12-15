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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A member's reputation list as a page shows it (REQ-REP-006): one row per scope of a faction,
 * narrowed by the search and the recorded-state segment.
 *
 * <p>The segment counts follow the search but not the segment, so each segment tells how many rows
 * choosing it would show.
 *
 * @param rows the rows shown, in the backend's faction and scope order
 * @param recorded the rows matching the search that hold a standing
 * @param open the rows matching the search that hold none
 * @param narrowed whether a search or a segment narrows the list
 */
public record ReputationList(
    @NotNull @Unmodifiable List<ReputationRow> rows, int recorded, int open, boolean narrowed) {

  /** The list of a member who can rank no faction, or whose standings could not be read. */
  public static final ReputationList EMPTY = new ReputationList(List.of(), 0, 0, false);

  /**
   * Copies the rows.
   *
   * @param rows the rows shown
   * @param recorded the rows matching the search that hold a standing
   * @param open the rows matching the search that hold none
   * @param narrowed whether a search or a segment narrows the list
   */
  public ReputationList {
    rows = List.copyOf(rows);
  }

  /**
   * Builds the list from the backend's answer.
   *
   * @param response the factions with the member's standings
   * @param search a fragment of a faction's or scope's shown name, case ignored; blank for none
   * @param state the segment, or {@code null} for every row
   * @param locale the page locale the names are shown in
   * @return the rows the search and the segment keep, with the segment counts
   */
  public static @NotNull ReputationList of(
      @NotNull MemberReputationResponse response,
      @Nullable String search,
      @Nullable ReputationStateFilter state,
      @Nullable Locale locale) {
    String needle = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
    List<ReputationRow> shown = new ArrayList<>();
    int recorded = 0;
    int open = 0;
    for (MemberReputationFactionDto faction : response.factions()) {
      String factionName = faction.displayName(locale);
      for (MemberReputationScopeDto scope : faction.scopes()) {
        String scopeName = scope.displayName(locale);
        if (!matches(needle, factionName, scopeName)) {
          continue;
        }
        ReputationRow row =
            new ReputationRow(
                faction.id(), factionName, scope.id(), scopeName, scope.standings(), scope.entry());
        if (row.recorded()) {
          recorded++;
        } else {
          open++;
        }
        if (state == null || state.keeps(row)) {
          shown.add(row);
        }
      }
    }
    return new ReputationList(shown, recorded, open, !needle.isEmpty() || state != null);
  }

  /**
   * Tells whether a row's names contain the search.
   *
   * @param needle the lower-cased search, empty for none
   * @param faction the faction's shown name
   * @param scope the scope's shown name
   * @return {@code true} without a search or when either name contains it
   */
  private static boolean matches(
      @NotNull String needle, @NotNull String faction, @NotNull String scope) {
    return needle.isEmpty()
        || faction.toLowerCase(Locale.ROOT).contains(needle)
        || scope.toLowerCase(Locale.ROOT).contains(needle);
  }
}
