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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Unit tests for {@link ExpectedPrice} (REQ-DATA-030). */
class ExpectedPriceTest {

  private static final BigDecimal LAST = new BigDecimal("600000");
  private static final BigDecimal AVERAGE = new BigDecimal("540000.5");

  @Test
  void theAverageCounts_atItsOwnScale() {
    assertThat(ExpectedPrice.of(LAST, AVERAGE)).isEqualTo(AVERAGE);
  }

  @Test
  void withoutAnAverage_theLastReportedPriceCounts() {
    assertThat(ExpectedPrice.of(LAST, null)).isEqualTo(LAST);
  }

  @ParameterizedTest
  @CsvSource({"0", "0.00", "-1"})
  void anAverageThatIsNotPositive_isNoData(BigDecimal average) {
    assertThat(ExpectedPrice.of(LAST, average)).isEqualTo(LAST);
  }

  @ParameterizedTest
  @CsvSource(
      value = {"null", "0", "0.00", "-1"},
      nullValues = "null")
  void aSideWithoutAPositiveLastPrice_isNotTraded_alsoWithAStoredAverage(BigDecimal last) {
    assertThat(ExpectedPrice.of(last, AVERAGE)).isNull();
    assertThat(ExpectedPrice.of(last, null)).isNull();
  }
}
