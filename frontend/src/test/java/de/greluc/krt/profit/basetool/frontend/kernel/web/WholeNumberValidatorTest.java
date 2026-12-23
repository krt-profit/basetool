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
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests which amounts {@link WholeNumberValidator} takes for whole, and that it answers at once.
 */
class WholeNumberValidatorTest {

  private static final Duration AT_ONCE = Duration.ofSeconds(2);

  private final WholeNumberValidator validator = new WholeNumberValidator();

  @Test
  void anAbsentAmountIsValid() {
    assertThat(validator.isValid(null, null)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"0", "0.00", "0E+5", "0E-5", "500", "500.00", "5E+2", "-500", "-500.00", "-5E+2"})
  void anAmountWithoutFractionIsWhole(String amount) {
    assertThat(isValidAtOnce(amount)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"500.50", "0.5", "0.001", "5E-1", "-500.50", "-0.5", "-5E-1"})
  void anAmountWithFractionIsNotWhole(String amount) {
    assertThat(isValidAtOnce(amount)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"1E+10000000", "-1E+10000000", "10E+2147483647", "0E+10000000"})
  void aVeryLargePositiveExponentIsWholeAndAnsweredAtOnce(String amount) {
    assertThat(isValidAtOnce(amount)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"1E-10000000", "-1E-10000000", "1E-2147483647"})
  void aVeryLargeNegativeExponentIsNotWholeAndAnsweredAtOnce(String amount) {
    assertThat(isValidAtOnce(amount)).isFalse();
  }

  private boolean isValidAtOnce(String amount) {
    BigDecimal value = new BigDecimal(amount);
    return assertTimeoutPreemptively(AT_ONCE, () -> validator.isValid(value, null));
  }
}
