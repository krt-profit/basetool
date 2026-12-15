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

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Unit test of {@link ReputationList} and {@link ReputationStateFilter} (REQ-REP-006): one row per
 * scope in the backend's order, the search over both names, the segment, and segment counts that
 * follow the search but not the segment.
 */
class ReputationListTest {

  private static final MemberReputationStandingDto NEUTRAL =
      new MemberReputationStandingDto(UUID.randomUUID(), "Neutral", null, false);
  private static final MemberReputationStandingDto TRUSTED =
      new MemberReputationStandingDto(UUID.randomUUID(), "Trusted", "Vertraut", true);

  private static final MemberReputationScopeDto SECURITY =
      new MemberReputationScopeDto(
          UUID.randomUUID(),
          "Security",
          null,
          List.of(NEUTRAL, TRUSTED),
          new MemberReputationEntryDto(TRUSTED.id(), 2L, Instant.parse("2026-12-14T17:30:00Z")));
  private static final MemberReputationScopeDto HAULING =
      new MemberReputationScopeDto(
          UUID.randomUUID(), "Hauling", "Fracht", List.of(NEUTRAL, TRUSTED), null);
  private static final MemberReputationScopeDto BOUNTY =
      new MemberReputationScopeDto(
          UUID.randomUUID(), "Bounty Hunting", null, List.of(NEUTRAL), null);

  private static final MemberReputationResponse RESPONSE =
      new MemberReputationResponse(
          List.of(
              new MemberReputationFactionDto(
                  UUID.randomUUID(), "Crusader Security", null, List.of(SECURITY, HAULING)),
              new MemberReputationFactionDto(
                  UUID.randomUUID(), "Eckhart Security", null, List.of(BOUNTY))));

  @Test
  void everyScopeIsARowInTheBackendsOrderWithItsStanding() {
    ReputationList list = ReputationList.of(RESPONSE, null, null, Locale.ENGLISH);

    assertThat(list.rows())
        .extracting(ReputationRow::faction, ReputationRow::scope)
        .containsExactly(
            tuple("Crusader Security", "Security"),
            tuple("Crusader Security", "Hauling"),
            tuple("Eckhart Security", "Bounty Hunting"));
    ReputationRow security = list.rows().getFirst();
    assertThat(security.recorded()).isTrue();
    assertThat(security.holds(TRUSTED)).isTrue();
    assertThat(security.holds(NEUTRAL)).isFalse();
    assertThat(list.rows().get(1).recorded()).isFalse();
    assertThat(list.recorded()).isEqualTo(1);
    assertThat(list.open()).isEqualTo(2);
    assertThat(list.narrowed()).isFalse();
  }

  @Test
  void theSearchMatchesTheFactionOrTheScopeIgnoringCase() {
    assertThat(ReputationList.of(RESPONSE, "  ECKHART ", null, Locale.ENGLISH).rows())
        .extracting(ReputationRow::scope)
        .containsExactly("Bounty Hunting");
    assertThat(ReputationList.of(RESPONSE, "haul", null, Locale.ENGLISH).rows())
        .extracting(ReputationRow::faction)
        .containsExactly("Crusader Security");
    ReputationList none = ReputationList.of(RESPONSE, "Vanduul", null, Locale.ENGLISH);
    assertThat(none.rows()).isEmpty();
    assertThat(none.narrowed()).isTrue();
  }

  @Test
  void theSegmentKeepsItsRowsWhileTheCountsFollowOnlyTheSearch() {
    ReputationList recorded =
        ReputationList.of(RESPONSE, "", ReputationStateFilter.RECORDED, Locale.ENGLISH);
    assertThat(recorded.rows()).extracting(ReputationRow::scope).containsExactly("Security");
    assertThat(recorded.recorded()).isEqualTo(1);
    assertThat(recorded.open()).isEqualTo(2);
    assertThat(recorded.narrowed()).isTrue();

    ReputationList open =
        ReputationList.of(RESPONSE, "Crusader", ReputationStateFilter.OPEN, Locale.ENGLISH);
    assertThat(open.rows()).extracting(ReputationRow::scope).containsExactly("Hauling");
    assertThat(open.recorded()).isEqualTo(1);
    assertThat(open.open()).isEqualTo(1);
  }

  @Test
  void theSegmentIsReadByItsConstantNameAndAnythingElseKeepsEveryRow() {
    assertThat(ReputationStateFilter.parse("RECORDED")).isEqualTo(ReputationStateFilter.RECORDED);
    assertThat(ReputationStateFilter.parse("OPEN")).isEqualTo(ReputationStateFilter.OPEN);
    assertThat(ReputationStateFilter.parse("open")).isNull();
    assertThat(ReputationStateFilter.parse("")).isNull();
    assertThat(ReputationStateFilter.parse(null)).isNull();
  }

  @Test
  void anAbsentAnswerPartReadsAsEmpty() {
    MemberReputationResponse empty = new MemberReputationResponse(null);
    assertThat(ReputationList.of(empty, null, null, Locale.GERMAN).rows()).isEmpty();
    assertThat(new MemberReputationFactionDto(UUID.randomUUID(), "Rayari", null, null).scopes())
        .isEmpty();
    assertThat(new MemberReputationScopeDto(UUID.randomUUID(), "X", null, null, null).standings())
        .isEmpty();
    assertThat(ReputationList.EMPTY.rows()).isEmpty();
  }
}
