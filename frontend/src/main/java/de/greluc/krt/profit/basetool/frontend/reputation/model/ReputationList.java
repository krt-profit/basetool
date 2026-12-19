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
 * A member's reputation list as a page shows it (REQ-REP-006): one group per faction with one row
 * per scope, narrowed by the search and the recorded-state segment.
 *
 * <p>The segment counts follow the search but not the segment, so each segment tells how many
 * scopes choosing it would show.
 *
 * @param groups the factions shown, in the backend's faction and scope order; none without a row
 * @param recorded the scopes matching the search that hold a standing
 * @param open the scopes matching the search that hold none
 * @param narrowed whether a search or a segment narrows the list
 */
public record ReputationList(
    @NotNull @Unmodifiable List<ReputationFactionGroup> groups,
    int recorded,
    int open,
    boolean narrowed) {

  /** The list of a member who can rank no faction, or whose standings could not be read. */
  public static final ReputationList EMPTY = new ReputationList(List.of(), 0, 0, false);

  /**
   * Copies the groups.
   *
   * @param groups the factions shown
   * @param recorded the scopes matching the search that hold a standing
   * @param open the scopes matching the search that hold none
   * @param narrowed whether a search or a segment narrows the list
   */
  public ReputationList {
    groups = List.copyOf(groups);
  }

  /**
   * Builds the list from the backend's answer.
   *
   * @param response the factions with the member's standings
   * @param search a fragment of a faction's or scope's shown name, case ignored; blank for none
   * @param state the segment, or {@code null} for every scope
   * @param locale the page locale the names are shown in
   * @return the factions with the scopes the search and the segment keep, with the segment counts
   */
  public static @NotNull ReputationList of(
      @NotNull MemberReputationResponse response,
      @Nullable String search,
      @Nullable ReputationStateFilter state,
      @Nullable Locale locale) {
    String needle = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
    List<ReputationFactionGroup> groups = new ArrayList<>();
    int recorded = 0;
    int open = 0;
    for (MemberReputationFactionDto faction : response.factions()) {
      List<ReputationRow> rows = rowsOf(faction, locale);
      List<ReputationRow> found = rows.stream().filter(row -> matches(needle, row)).toList();
      int foundRecorded = recordedIn(found);
      recorded += foundRecorded;
      open += found.size() - foundRecorded;
      List<ReputationRow> shown =
          state == null ? found : found.stream().filter(state::keeps).toList();
      if (!shown.isEmpty()) {
        groups.add(
            new ReputationFactionGroup(
                faction.id(), shown.getFirst().faction(), shown, recordedIn(rows), rows.size()));
      }
    }
    return new ReputationList(groups, recorded, open, !needle.isEmpty() || state != null);
  }

  /**
   * Builds the rows of every scope of one faction.
   *
   * @param faction the faction with its scopes and the member's standings
   * @param locale the page locale the names are shown in
   * @return one row per scope, in the backend's order
   */
  private static @NotNull @Unmodifiable List<ReputationRow> rowsOf(
      @NotNull MemberReputationFactionDto faction, @Nullable Locale locale) {
    String factionName = faction.displayName(locale);
    return faction.scopes().stream()
        .map(scope ->
            new ReputationRow(
                faction.id(),
                factionName,
                scope.id(),
                scope.displayName(locale),
                scope.standings(),
                scope.entry()))
        .toList();
  }

  /**
   * Counts the rows that hold a standing.
   *
   * @param rows the rows
   * @return how many of them are recorded
   */
  private static int recordedIn(@NotNull List<ReputationRow> rows) {
    return (int) rows.stream().filter(ReputationRow::recorded).count();
  }

  /**
   * Tells whether a row's names contain the search.
   *
   * @param needle the lower-cased search, empty for none
   * @param row the row
   * @return {@code true} without a search or when the faction's or the scope's name contains it
   */
  private static boolean matches(@NotNull String needle, @NotNull ReputationRow row) {
    return needle.isEmpty()
        || row.faction().toLowerCase(Locale.ROOT).contains(needle)
        || row.scope().toLowerCase(Locale.ROOT).contains(needle);
  }
}
