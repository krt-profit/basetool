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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Tests which amounts {@link WholeNumberValidator} takes for whole, up to the largest exponent. */
class WholeNumberValidatorTest {

  private final WholeNumberValidator validator = new WholeNumberValidator();

  @Test
  void anAbsentAmountIsValid() {
    assertThat(validator.isValid(null, null)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"0", "0.00", "0E+5", "0E-5", "500", "500.00", "5E+2", "-500", "-500.00", "-5E+2"})
  void anAmountWithoutFractionIsWhole(String amount) {
    assertThat(isWhole(amount)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"500.50", "0.5", "0.001", "5E-1", "-500.50", "-0.5", "-5E-1"})
  void anAmountWithFractionIsNotWhole(String amount) {
    assertThat(isWhole(amount)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"1E+2147483647", "-1E+2147483647", "10E+2147483647", "0E+2147483647"})
  void theLargestPositiveExponentIsWhole(String amount) {
    assertThat(isWhole(amount)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"1E-2147483647", "-1E-2147483647"})
  void theLargestNegativeExponentIsNotWhole(String amount) {
    assertThat(isWhole(amount)).isFalse();
  }

  private boolean isWhole(String amount) {
    return validator.isValid(new BigDecimal(amount), null);
  }
}
