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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.PriceAge;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** A price's age band and its availability at every limit (REQ-TRADE-004, REQ-TRADE-005). */
class PriceRulesTest {

  private static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");

  private final PriceRules rules = new PriceRules(Duration.ofDays(7), Duration.ofDays(15), 3, 5);

  @ParameterizedTest
  @CsvSource({
    "PT0S, FRESH",
    "P7D, FRESH",
    "P7DT1S, STALE",
    "P15D, STALE",
    "P15DT1S, EXPIRED",
  })
  void aPricesBandFollowsFromItsAge(Duration age, PriceAge band) {
    assertThat(rules.age(NOW.minus(age), NOW)).isEqualTo(band);
  }

  @Test
  void aReportFromTheFutureIsFresh() {
    assertThat(rules.age(NOW.plusSeconds(90), NOW)).isEqualTo(PriceAge.FRESH);
  }

  @Test
  void aPriceWithoutReportTimeIsExpired() {
    assertThat(rules.age(null, NOW)).isEqualTo(PriceAge.EXPIRED);
  }

  @ParameterizedTest
  @CsvSource({"2, false", "3, true", "7, true"})
  void stockIsProbablyAvailableFromTheLowestBuyGradeOn(int grade, boolean available) {
    assertThat(rules.isPurchaseLikely(PriceAge.FRESH, grade)).isEqualTo(available);
  }

  @ParameterizedTest
  @CsvSource({"1, true", "5, true", "6, false"})
  void demandIsProbablyAvailableUpToTheHighestSellGrade(int grade, boolean available) {
    assertThat(rules.isSaleLikely(PriceAge.FRESH, grade)).isEqualTo(available);
  }

  @Test
  void aStalePriceIsNeverProbablyAvailable() {
    assertThat(rules.isPurchaseLikely(PriceAge.STALE, 7)).isFalse();
    assertThat(rules.isSaleLikely(PriceAge.STALE, 1)).isFalse();
  }

  @Test
  void aSideThatIsNotTradedIsNotProbablyAvailable() {
    assertThat(rules.isPurchaseLikely(PriceAge.FRESH, 0)).isFalse();
    assertThat(rules.isSaleLikely(PriceAge.FRESH, 0)).isFalse();
  }

  @Test
  void aPriceWithoutGradeIsNotProbablyAvailable() {
    assertThat(rules.isPurchaseLikely(PriceAge.FRESH, null)).isFalse();
    assertThat(rules.isSaleLikely(PriceAge.FRESH, null)).isFalse();
  }
}
