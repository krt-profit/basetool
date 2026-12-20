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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/**
 * A faction reputation names the UEX factions of its own name, else of its game factions' names
 * (REQ-P4K-110).
 */
class UexFactionMatchesTest {

  private static final Faction DEFENSE_FORCE = faction("Civilian Defense Force");
  private static final Faction XIAN = faction("Xi'an Empire");
  private static final Faction VANDUUL = faction("Vanduul Clans\u200e");
  private static final Faction HURSTON = faction("Hurston Dynamics");
  private static final Faction HURSTON_TWIN = faction("Hurston-Dynamics");

  private final UexFactionMatches matches =
      new UexFactionMatches(List.of(DEFENSE_FORCE, XIAN, VANDUUL, HURSTON, HURSTON_TWIN));

  @Test
  void theReputationsOwnName_matchesNormalised() {
    assertThat(matches.candidates("civilian  defense-force", List.of()))
        .containsExactly(DEFENSE_FORCE);
    assertThat(matches.candidates("Xi\u2019an Empire", List.of()))
        .as("every run of other characters is one space")
        .containsExactly(XIAN);
    assertThat(matches.candidates("Xian Empire", List.of())).isEmpty();
    assertThat(matches.candidates("Vanduul Clans", List.of()))
        .as("UEX's invisible direction mark is dropped")
        .containsExactly(VANDUUL);
  }

  @Test
  void twoUexFactionsOfOneNormalisedName_areBothCandidates() {
    assertThat(matches.candidates("Hurston Dynamics", List.of()))
        .containsExactlyInAnyOrder(HURSTON, HURSTON_TWIN);
  }

  @Test
  void withoutAHitByItsOwnName_theGameFactionsNamesMatch() {
    assertThat(matches.candidates("Hurston Security", List.of("Civilian Defense Force", "CDF")))
        .containsExactly(DEFENSE_FORCE);
    assertThat(matches.candidates("Civilian Defense Force", List.of("Xi'an Empire")))
        .as("the own name wins over the game factions' names")
        .containsExactly(DEFENSE_FORCE);
  }

  @Test
  void aReputationWithoutAnyName_isNotNamed() {
    assertThat(UexFactionMatches.named(null, List.of())).isFalse();
    assertThat(UexFactionMatches.named(" - ", List.of())).isFalse();
    assertThat(UexFactionMatches.named(null, List.of("UEE Navy"))).isTrue();
    assertThat(matches.candidates(null, List.of())).isEmpty();
  }

  /**
   * Builds a UEX faction.
   *
   * @param name its name
   * @return the faction with a random id
   */
  private static @NotNull Faction faction(@NotNull String name) {
    Faction faction = new Faction();
    faction.setId(UUID.randomUUID());
    faction.setName(name);
    return faction;
  }
}
