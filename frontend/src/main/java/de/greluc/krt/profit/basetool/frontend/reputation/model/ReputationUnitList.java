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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The unit reputation overview as the page shows it (REQ-REP-007): one group per faction, in it one
 * group per scope with one row per standing somebody in reach holds, highest standing first,
 * narrowed by the search, the faction, the scope and the minimum standing; with the choices of the
 * filters.
 *
 * @param groups the factions shown; none without a row
 * @param factions the faction filter's choices, in the backend's order
 * @param scopes the scope filter's choices with their ladders, sorted by name
 * @param narrowed whether a search or a filter narrows the rows
 */
public record ReputationUnitList(
    @NotNull @Unmodifiable List<ReputationUnitFactionGroup> groups,
    @NotNull @Unmodifiable List<ReputationUnitOption> factions,
    @NotNull @Unmodifiable List<ReputationUnitScopeOption> scopes,
    boolean narrowed) {

  /** The overview that could not be read. */
  public static final ReputationUnitList EMPTY =
      new ReputationUnitList(List.of(), List.of(), List.of(), false);

  /**
   * Copies the lists.
   *
   * @param groups the factions shown
   * @param factions the faction filter's choices
   * @param scopes the scope filter's choices
   * @param narrowed whether a search or a filter narrows the rows
   */
  public ReputationUnitList {
    groups = List.copyOf(groups);
    factions = List.copyOf(factions);
    scopes = List.copyOf(scopes);
  }

  /**
   * Builds the overview from the backend's answer.
   *
   * @param response every faction with its scopes, ladders and holders
   * @param filter the search and the filters
   * @param locale the page locale the names are shown in
   * @return the factions with the rows the filter keeps, with the filters' choices
   */
  public static @NotNull ReputationUnitList of(
      @NotNull ReputationUnitOverviewResponse response,
      @NotNull ReputationUnitFilter filter,
      @Nullable Locale locale) {
    List<ReputationUnitOption> factions = new ArrayList<>();
    Map<UUID, ReputationUnitScopeOption> scopes = new LinkedHashMap<>();
    for (ReputationUnitFactionDto faction : response.factions()) {
      factions.add(new ReputationUnitOption(faction.id(), faction.displayName(locale)));
      for (ReputationUnitScopeDto scope : faction.scopes()) {
        scopes.computeIfAbsent(scope.id(), _ -> scopeOption(scope, locale));
      }
    }
    int minRank = minRank(filter, scopes);
    String needle = filter.needle();
    List<ReputationUnitFactionGroup> groups = new ArrayList<>();
    for (ReputationUnitFactionDto faction : response.factions()) {
      if (filter.factionId() == null || filter.factionId().equals(faction.id())) {
        List<ReputationUnitScopeGroup> scopeGroups =
            scopeGroupsOf(faction, filter.scopeId(), minRank, needle, locale);
        if (!scopeGroups.isEmpty()) {
          groups.add(
              new ReputationUnitFactionGroup(
                  faction.id(), faction.displayName(locale), scopeGroups));
        }
      }
    }
    List<ReputationUnitScopeOption> sortedScopes =
        scopes.values().stream()
            .sorted(
                Comparator.comparing(
                    ReputationUnitScopeOption::name, String.CASE_INSENSITIVE_ORDER))
            .toList();
    return new ReputationUnitList(groups, factions, sortedScopes, filter.narrowed());
  }

  /**
   * Returns the ladder of the scope the filter keeps, for the minimum-standing choices.
   *
   * @param scopeId the scope the filter keeps, or {@code null}
   * @return the scope's standings, lowest first; empty without a scope or for an unknown one
   */
  public @NotNull @Unmodifiable List<ReputationUnitOption> ladderOf(@Nullable UUID scopeId) {
    return scopes.stream()
        .filter(scope -> scope.id().equals(scopeId))
        .findFirst()
        .map(ReputationUnitScopeOption::ladder)
        .orElse(List.of());
  }

  /**
   * Builds the scope groups of one faction, leaving out the scopes the scope filter misses and the
   * ones without a row.
   *
   * @param faction the faction
   * @param scopeId the scope the filter keeps, or {@code null} for every scope
   * @param minRank the lowest ladder index to keep, {@code 0} for every standing
   * @param needle the lower-cased search, empty for none
   * @param locale the page locale
   * @return the faction's scope groups, in the backend's order
   */
  private static @NotNull List<ReputationUnitScopeGroup> scopeGroupsOf(
      @NotNull ReputationUnitFactionDto faction,
      @Nullable UUID scopeId,
      int minRank,
      @NotNull String needle,
      @Nullable Locale locale) {
    List<ReputationUnitScopeGroup> groups = new ArrayList<>();
    for (ReputationUnitScopeDto scope : faction.scopes()) {
      if (scopeId == null || scopeId.equals(scope.id())) {
        List<ReputationUnitRow> rows = rowsOf(faction, scope, minRank, needle, locale);
        if (!rows.isEmpty()) {
          groups.add(new ReputationUnitScopeGroup(scope.id(), rows.getFirst().scope(), rows));
        }
      }
    }
    return groups;
  }

  /**
   * Builds the rows of one scope of one faction, highest standing first, leaving out the standings
   * nobody holds, the ones below the minimum and the ones the search misses.
   *
   * @param faction the faction
   * @param scope the scope
   * @param minRank the lowest ladder index to keep, {@code 0} for every standing
   * @param needle the lower-cased search, empty for none
   * @param locale the page locale
   * @return the rows the filters keep, highest standing first
   */
  private static @NotNull List<ReputationUnitRow> rowsOf(
      @NotNull ReputationUnitFactionDto faction,
      @NotNull ReputationUnitScopeDto scope,
      int minRank,
      @NotNull String needle,
      @Nullable Locale locale) {
    String factionName = faction.displayName(locale);
    String scopeName = scope.displayName(locale);
    List<ReputationUnitStandingDto> ladder = scope.standings();
    List<ReputationUnitRow> rows = new ArrayList<>();
    for (int rank = ladder.size() - 1; rank >= minRank; rank--) {
      ReputationUnitStandingDto step = ladder.get(rank);
      if (step.holders().isEmpty()) {
        continue;
      }
      String standingName = step.standing().displayName(locale);
      List<String> names = step.holders().stream().map(ReputationUnitHolderDto::name).toList();
      if (matches(needle, factionName, scopeName, standingName, names)) {
        rows.add(
            new ReputationUnitRow(
                faction.id(),
                factionName,
                scope.id(),
                scopeName,
                step.standing().id(),
                standingName,
                rank + 1,
                ladder.size(),
                step.holders()));
      }
    }
    return rows;
  }

  /**
   * Reads the ladder index the minimum standing stands at.
   *
   * @param filter the filter
   * @param scopes the scope choices, by id
   * @return the index, or {@code 0} without a scope, without a minimum or for a minimum off the
   *     scope's ladder
   */
  private static int minRank(
      @NotNull ReputationUnitFilter filter, @NotNull Map<UUID, ReputationUnitScopeOption> scopes) {
    UUID scopeId = filter.scopeId();
    UUID minStandingId = filter.minStandingId();
    if (scopeId == null || minStandingId == null || !scopes.containsKey(scopeId)) {
      return 0;
    }
    return Math.max(0, scopes.get(scopeId).rankOf(minStandingId));
  }

  /**
   * Builds the scope filter's choice of one scope.
   *
   * @param scope the scope
   * @param locale the page locale
   * @return the choice with the scope's ladder
   */
  private static @NotNull ReputationUnitScopeOption scopeOption(
      @NotNull ReputationUnitScopeDto scope, @Nullable Locale locale) {
    return new ReputationUnitScopeOption(
        scope.id(),
        scope.displayName(locale),
        scope.standings().stream()
            .map(step ->
                new ReputationUnitOption(step.standing().id(), step.standing().displayName(locale)))
            .toList());
  }

  /**
   * Tells whether a row's names contain the search.
   *
   * @param needle the lower-cased search, empty for none
   * @param faction the faction's shown name
   * @param scope the scope's shown name
   * @param standing the standing's shown name
   * @param holders the holders' names
   * @return {@code true} without a search or when any name contains it
   */
  private static boolean matches(
      @NotNull String needle,
      @NotNull String faction,
      @NotNull String scope,
      @NotNull String standing,
      @NotNull List<String> holders) {
    if (needle.isEmpty()) {
      return true;
    }
    return contains(faction, needle)
        || contains(scope, needle)
        || contains(standing, needle)
        || holders.stream().anyMatch(holder -> contains(holder, needle));
  }

  /**
   * Tells whether a name contains the search, case ignored.
   *
   * @param name the name
   * @param needle the lower-cased search
   * @return whether the lower-cased name contains it
   */
  private static boolean contains(@NotNull String name, @NotNull String needle) {
    return name.toLowerCase(Locale.ROOT).contains(needle);
  }
}
