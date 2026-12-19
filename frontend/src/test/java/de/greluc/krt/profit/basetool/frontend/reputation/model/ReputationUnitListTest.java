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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Unit test of {@link ReputationUnitList} and {@link ReputationUnitFilter} (REQ-REP-007): one group
 * per faction and per scope, one row per standing somebody holds, highest first within a scope,
 * with its ladder step; the search over every name; the faction, scope and minimum-standing
 * filters; and the filters' choices.
 */
class ReputationUnitListTest {

  private static final MemberReputationStandingDto NEUTRAL =
      new MemberReputationStandingDto(UUID.randomUUID(), "Neutral", null, false);
  private static final MemberReputationStandingDto LIKED =
      new MemberReputationStandingDto(UUID.randomUUID(), "Liked", "Gemocht", false);
  private static final MemberReputationStandingDto TRUSTED =
      new MemberReputationStandingDto(UUID.randomUUID(), "Trusted", "Vertraut", true);

  private static final UUID CRUSADER = UUID.randomUUID();
  private static final UUID ECKHART = UUID.randomUUID();
  private static final UUID SECURITY = UUID.randomUUID();
  private static final UUID HAULING = UUID.randomUUID();
  private static final UUID BOUNTY = UUID.randomUUID();

  private static final ReputationUnitOverviewResponse RESPONSE =
      new ReputationUnitOverviewResponse(
          List.of(
              new ReputationUnitFactionDto(
                  CRUSADER,
                  "Crusader Security",
                  null,
                  List.of(
                      new ReputationUnitScopeDto(
                          SECURITY,
                          "Security",
                          "Sicherheit",
                          List.of(
                              step(NEUTRAL, "Zed"),
                              step(LIKED),
                              step(TRUSTED, "Ada", "Bob", "Cy", "Dee", "Eve"))),
                      new ReputationUnitScopeDto(
                          HAULING, "Hauling", "Fracht", List.of(step(NEUTRAL), step(TRUSTED))))),
              new ReputationUnitFactionDto(
                  ECKHART,
                  "Eckhart Security",
                  null,
                  List.of(
                      new ReputationUnitScopeDto(
                          BOUNTY,
                          "Bounty Hunting",
                          null,
                          List.of(step(NEUTRAL), step(TRUSTED, "Zed"))),
                      new ReputationUnitScopeDto(
                          SECURITY,
                          "Security",
                          "Sicherheit",
                          List.of(step(NEUTRAL), step(LIKED, "Bob"), step(TRUSTED)))))));

  /**
   * Builds one step of a ladder with its holders.
   *
   * @param standing the standing
   * @param holders the holders' names, sorted as the backend sends them
   * @return the step
   */
  private static ReputationUnitStandingDto step(
      MemberReputationStandingDto standing, String... holders) {
    return new ReputationUnitStandingDto(
        standing,
        Arrays.stream(holders).map(name -> new ReputationUnitHolderDto(name, true)).toList());
  }

  /**
   * Builds the list for a filter read from query values.
   *
   * @param search the search
   * @param faction the faction filter
   * @param scope the scope filter
   * @param min the minimum-standing filter
   * @return the list in English
   */
  private static ReputationUnitList list(String search, UUID faction, UUID scope, UUID min) {
    return ReputationUnitList.of(
        RESPONSE,
        ReputationUnitFilter.parse(search, text(faction), text(scope), text(min)),
        Locale.ENGLISH);
  }

  /**
   * Writes an id as its query value.
   *
   * @param id the id, or {@code null}
   * @return the value, or {@code null}
   */
  private static String text(UUID id) {
    return id == null ? null : id.toString();
  }

  /**
   * Flattens a list's faction and scope groups into its rows, in the order the page shows them.
   *
   * @param list the list
   * @return every row of every scope of every faction
   */
  private static List<ReputationUnitRow> rowsOf(ReputationUnitList list) {
    return list.groups().stream()
        .flatMap(group -> group.scopes().stream())
        .flatMap(scope -> scope.rows().stream())
        .toList();
  }

  @Test
  void everyHeldStandingIsARow_highestFirstWithinItsScope_inTheBackendsOrder() {
    ReputationUnitList list = ReputationUnitList.of(RESPONSE, ReputationUnitFilter.NONE, null);

    assertThat(rowsOf(list))
        .extracting(
            ReputationUnitRow::faction, ReputationUnitRow::scope, ReputationUnitRow::standing)
        .containsExactly(
            tuple("Crusader Security", "Security", "Trusted"),
            tuple("Crusader Security", "Security", "Neutral"),
            tuple("Eckhart Security", "Bounty Hunting", "Trusted"),
            tuple("Eckhart Security", "Security", "Liked"));
    ReputationUnitRow trusted = rowsOf(list).getFirst();
    assertThat(trusted.standingId()).isEqualTo(TRUSTED.id());
    assertThat(trusted.shownHolders())
        .extracting(ReputationUnitHolderDto::name)
        .containsExactly("Ada", "Bob", "Cy", "Dee");
    assertThat(trusted.moreHolders())
        .extracting(ReputationUnitHolderDto::name)
        .containsExactly("Eve");
    assertThat(rowsOf(list).get(1).moreHolders()).isEmpty();
    assertThat(list.narrowed()).isFalse();
  }

  @Test
  void theRowsAreGroupedByFactionAndScope_leavingOutScopesWithoutARow() {
    ReputationUnitList list = ReputationUnitList.of(RESPONSE, ReputationUnitFilter.NONE, null);

    assertThat(list.groups())
        .extracting(ReputationUnitFactionGroup::factionId, ReputationUnitFactionGroup::faction)
        .containsExactly(tuple(CRUSADER, "Crusader Security"), tuple(ECKHART, "Eckhart Security"));
    assertThat(list.groups().getFirst().scopes())
        .extracting(ReputationUnitScopeGroup::scopeId, ReputationUnitScopeGroup::scope)
        .containsExactly(tuple(SECURITY, "Security"));
    assertThat(list.groups().get(1).scopes())
        .extracting(ReputationUnitScopeGroup::scope)
        .containsExactly("Bounty Hunting", "Security");
    assertThat(list("", null, HAULING, null).groups()).isEmpty();
  }

  @Test
  void aRowCarriesItsStandingsStepOnTheScopesLadder() {
    assertThat(rowsOf(ReputationUnitList.of(RESPONSE, ReputationUnitFilter.NONE, null)))
        .extracting(ReputationUnitRow::standing, ReputationUnitRow::step, ReputationUnitRow::steps)
        .containsExactly(
            tuple("Trusted", 3, 3),
            tuple("Neutral", 1, 3),
            tuple("Trusted", 2, 2),
            tuple("Liked", 2, 3));
  }

  @Test
  void theFiltersOfferEveryFactionInOrder_andEveryScopeOnceByNameWithItsLadder() {
    ReputationUnitList list = ReputationUnitList.of(RESPONSE, ReputationUnitFilter.NONE, null);

    assertThat(list.factions())
        .extracting(ReputationUnitOption::id, ReputationUnitOption::name)
        .containsExactly(tuple(CRUSADER, "Crusader Security"), tuple(ECKHART, "Eckhart Security"));
    assertThat(list.scopes())
        .extracting(ReputationUnitScopeOption::id, ReputationUnitScopeOption::name)
        .containsExactly(
            tuple(BOUNTY, "Bounty Hunting"),
            tuple(HAULING, "Hauling"),
            tuple(SECURITY, "Security"));
    assertThat(list.ladderOf(SECURITY))
        .extracting(ReputationUnitOption::name)
        .containsExactly("Neutral", "Liked", "Trusted");
    assertThat(list.ladderOf(null)).isEmpty();
    assertThat(list.ladderOf(UUID.randomUUID())).isEmpty();
  }

  @Test
  void theSearchMatchesAFactionScopeStandingOrHolderIgnoringCase() {
    assertThat(rowsOf(list(" zed ", null, null, null)))
        .extracting(ReputationUnitRow::scope, ReputationUnitRow::standing)
        .containsExactly(tuple("Security", "Neutral"), tuple("Bounty Hunting", "Trusted"));
    assertThat(rowsOf(list("LIKED", null, null, null)))
        .extracting(ReputationUnitRow::faction)
        .containsExactly("Eckhart Security");
    assertThat(rowsOf(list("bounty", null, null, null))).hasSize(1);
    ReputationUnitList none = list("Vanduul", null, null, null);
    assertThat(rowsOf(none)).isEmpty();
    assertThat(none.narrowed()).isTrue();
    assertThat(none.factions()).hasSize(2);
  }

  @Test
  void theFactionAndTheScopeKeepOnlyTheirRows() {
    assertThat(rowsOf(list("", ECKHART, null, null)))
        .extracting(ReputationUnitRow::scope)
        .containsExactly("Bounty Hunting", "Security");
    assertThat(rowsOf(list("", null, SECURITY, null)))
        .extracting(ReputationUnitRow::faction, ReputationUnitRow::standing)
        .containsExactly(
            tuple("Crusader Security", "Trusted"),
            tuple("Crusader Security", "Neutral"),
            tuple("Eckhart Security", "Liked"));
    assertThat(rowsOf(list("", CRUSADER, BOUNTY, null))).isEmpty();
  }

  @Test
  void theMinimumKeepsTheScopesStandingsFromItUp() {
    ReputationUnitList list = list("", null, SECURITY, LIKED.id());

    assertThat(rowsOf(list))
        .extracting(ReputationUnitRow::faction, ReputationUnitRow::standing)
        .containsExactly(tuple("Crusader Security", "Trusted"), tuple("Eckhart Security", "Liked"));
    assertThat(list.narrowed()).isTrue();
    assertThat(rowsOf(list("", null, SECURITY, TRUSTED.id())))
        .extracting(ReputationUnitRow::faction)
        .containsExactly("Crusader Security");
  }

  @Test
  void aMinimumOffTheScopesLadderKeepsEveryStandingOfTheScope() {
    assertThat(rowsOf(list("", null, BOUNTY, LIKED.id())))
        .extracting(ReputationUnitRow::standing)
        .containsExactly("Trusted");
  }

  @Test
  void aMinimumWithoutAScopeIsDropped_andAValueThatIsNoIdReadsAsNoFilter() {
    ReputationUnitFilter minOnly = ReputationUnitFilter.parse(null, "", " ", LIKED.id().toString());
    assertThat(minOnly).isEqualTo(ReputationUnitFilter.NONE);
    assertThat(minOnly.narrowed()).isFalse();

    ReputationUnitFilter garbled = ReputationUnitFilter.parse("  Ada ", "nope", "x", "y");
    assertThat(garbled.search()).isEqualTo("Ada");
    assertThat(garbled.factionId()).isNull();
    assertThat(garbled.scopeId()).isNull();
    assertThat(garbled.minStandingId()).isNull();
    assertThat(garbled.narrowed()).isTrue();
  }
}
