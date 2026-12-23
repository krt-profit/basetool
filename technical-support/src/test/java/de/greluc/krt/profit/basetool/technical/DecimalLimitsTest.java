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

package de.greluc.krt.profit.basetool.technical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Verifies the scale limit of an inbound decimal number (REQ-API-030). */
class DecimalLimitsTest {

  @Test
  void everyDoubleLiesWithinTheLimit() {
    assertThat(DecimalLimits.isWithinScale(new BigDecimal(Double.toString(Double.MIN_VALUE))))
        .isTrue();
    assertThat(DecimalLimits.isWithinScale(new BigDecimal(Double.toString(Double.MIN_NORMAL))))
        .isTrue();
    assertThat(DecimalLimits.isWithinScale(new BigDecimal(Double.toString(Double.MAX_VALUE))))
        .isTrue();
  }

  @Test
  void theLimitIsInclusiveInBothDirections() {
    assertThat(withScale(DecimalLimits.MAX_SCALE_MAGNITUDE)).isTrue();
    assertThat(withScale(-DecimalLimits.MAX_SCALE_MAGNITUDE)).isTrue();
    assertThat(withScale(DecimalLimits.MAX_SCALE_MAGNITUDE + 1)).isFalse();
    assertThat(withScale(-DecimalLimits.MAX_SCALE_MAGNITUDE - 1)).isFalse();
  }

  @Test
  void theExtremeScalesOfTheTypeAreBeyondTheLimit() {
    assertThat(withScale(Integer.MAX_VALUE)).isFalse();
    assertThat(withScale(Integer.MIN_VALUE)).isFalse();
  }

  @Test
  void aTextIsReadWithinBothLimitsOnly() {
    assertThat(DecimalLimits.parse("0.0050")).isEqualTo(new BigDecimal("0.0050"));
    assertThat(DecimalLimits.parse("1".repeat(DecimalLimits.MAX_TEXT_LENGTH))).isPositive();
    for (String refused :
        List.of("1E+326", "1E-326", "abc", "", "1".repeat(DecimalLimits.MAX_TEXT_LENGTH + 1))) {
      assertThatExceptionOfType(NumberFormatException.class)
          .isThrownBy(() -> DecimalLimits.parse(refused));
    }
  }

  private static boolean withScale(int scale) {
    return DecimalLimits.isWithinScale(new BigDecimal(BigInteger.ONE, scale));
  }
}
