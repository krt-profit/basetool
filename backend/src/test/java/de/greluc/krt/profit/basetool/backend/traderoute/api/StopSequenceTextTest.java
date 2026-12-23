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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The one shortening rule of a route's stop sequence (REQ-TRADE-079). */
class StopSequenceTextTest {

  private static final List<String> FIVE =
      List.of("Area18", "Baijini Point", "Port Tressler", "Everus Harbor", "Lorville");

  private static final String FULL =
      "Area18 → Baijini Point → Port Tressler → Everus Harbor → Lorville";
  private static final String FIRST_FALLBACK = "Area18 → Baijini Point → … (+2) → Lorville";
  private static final String SECOND_FALLBACK = "Area18 → … (+3) → Lorville";

  @Test
  void aSequenceThatFitsItsBudget_isWrittenInFull() {
    assertThat(StopSequenceText.of(FIVE, FULL.length())).isEqualTo(FULL);
  }

  @Test
  void oneCharacterTooLong_dropsTheNamesAfterTheSecond() {
    assertThat(StopSequenceText.of(FIVE, FULL.length() - 1)).isEqualTo(FIRST_FALLBACK);
    assertThat(StopSequenceText.of(FIVE, FIRST_FALLBACK.length())).isEqualTo(FIRST_FALLBACK);
  }

  @Test
  void aFirstFallbackThatDoesNotFit_keepsTheFirstAndTheLastName() {
    assertThat(StopSequenceText.of(FIVE, FIRST_FALLBACK.length() - 1)).isEqualTo(SECOND_FALLBACK);
  }

  @Test
  void threeStops_shortenToTheFirstAndTheLast_sinceTheSecondIsTheOnlyNameToDrop() {
    assertThat(StopSequenceText.of(List.of("Area18", "Baijini Point", "Lorville"), 20))
        .isEqualTo("Area18 → … (+1) → Lorville");
  }

  @Test
  void aNameIsNeverCut_evenWhenTheShortestFormExceedsTheBudget() {
    assertThat(StopSequenceText.of(FIVE, 10)).isEqualTo(SECOND_FALLBACK);
    assertThat(StopSequenceText.of(List.of("Area18", "Lorville"), 5))
        .isEqualTo("Area18 → Lorville");
    assertThat(StopSequenceText.of(List.of("Area18"), 3)).isEqualTo("Area18");
  }

  @Test
  void aPlaceAtConsecutiveStops_countsOnce() {
    assertThat(
            StopSequenceText.of(
                List.of("Area18", "Area18", "Lorville", "Area18"), StopSequenceText.DISPLAY_BUDGET))
        .isEqualTo("Area18 → Lorville → Area18");
    assertThat(
            StopSequenceText.of(
                List.of("Area18", "Baijini Point", "Baijini Point", "Port Tressler", "Lorville"),
                42))
        .isEqualTo("Area18 → Baijini Point → … (+1) → Lorville");
  }

  @Test
  void noStop_isAnEmptyText() {
    assertThat(StopSequenceText.of(List.of(), StopSequenceText.DISPLAY_BUDGET)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(ints = {StopSequenceText.AUDIT_LABEL_BUDGET, StopSequenceText.DISPLAY_BUDGET})
  void tenLongNames_fitBothBudgets(int budget) {
    List<String> names =
        List.of(
            "Terra Gateway",
            "Magnus Gateway",
            "Pyro Gateway",
            "Seraphim Station",
            "CRU-L1 Ambitious Dream Station",
            "ARC-L1 Wide Forest Station",
            "HUR-L2 Faithful Dream Station",
            "MIC-L1 Shallow Frontier Station",
            "Shubin Mining Facility SMCa-8",
            "Rayari Deltana Research Outpost");

    String text = StopSequenceText.of(names, budget);

    assertThat(text).hasSizeLessThanOrEqualTo(budget).contains("(+", "→ Rayari Deltana");
    assertThat(names).contains(text.substring(0, text.indexOf(" →")));
  }
}
