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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Whether stock and demand are probably there, at every limit (REQ-TRADE-005). */
class PriceRulesTest {

  private final PriceRules rules = new PriceRules(new TradePriceLimits(7, 15), 3, 5);

  @ParameterizedTest
  @CsvSource({"2, false", "3, true", "7, true"})
  void stockIsProbablyAvailableFromTheLowestBuyGradeOn(int grade, boolean available) {
    assertThat(rules.isPurchaseLikely(TradePriceAge.FRESH, grade)).isEqualTo(available);
  }

  @ParameterizedTest
  @CsvSource({"1, true", "5, true", "6, false"})
  void demandIsProbablyAvailableUpToTheHighestSellGrade(int grade, boolean available) {
    assertThat(rules.isSaleLikely(TradePriceAge.FRESH, grade)).isEqualTo(available);
  }

  @Test
  void aStalePriceIsNeverProbablyAvailable() {
    assertThat(rules.isPurchaseLikely(TradePriceAge.STALE, 7)).isFalse();
    assertThat(rules.isSaleLikely(TradePriceAge.STALE, 1)).isFalse();
  }

  @Test
  void aSideThatIsNotTradedIsNotProbablyAvailable() {
    assertThat(rules.isPurchaseLikely(TradePriceAge.FRESH, 0)).isFalse();
    assertThat(rules.isSaleLikely(TradePriceAge.FRESH, 0)).isFalse();
  }

  @Test
  void aPriceWithoutGradeIsNotProbablyAvailable() {
    assertThat(rules.isPurchaseLikely(TradePriceAge.FRESH, null)).isFalse();
    assertThat(rules.isSaleLikely(TradePriceAge.FRESH, null)).isFalse();
  }
}
