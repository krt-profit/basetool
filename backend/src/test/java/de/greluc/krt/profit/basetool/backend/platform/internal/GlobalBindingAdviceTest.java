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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.TypeMismatchException;
import org.springframework.web.bind.WebDataBinder;

/** Verifies the number limit the backend applies to a bound request parameter (REQ-API-030). */
class GlobalBindingAdviceTest {

  private final WebDataBinder binder = new WebDataBinder(null);

  @BeforeEach
  void applyTheAdvice() {
    new GlobalBindingAdvice().initBinder(binder);
  }

  @ParameterizedTest
  @ValueSource(strings = {"999999999999999.9999", "0.0001", "4.9E-324", "1E+325"})
  void aDecimalWithinTheNumberLimitBindsUnchanged(String number) {
    assertThat(binder.convertIfNecessary(number, BigDecimal.class))
        .isEqualTo(new BigDecimal(number));
  }

  @ParameterizedTest
  @ValueSource(strings = {"1E+326", "1E-326", "0E+326", "abc"})
  void aDecimalBeyondTheNumberLimitIsRefused(String number) {
    assertThatThrownBy(() -> binder.convertIfNecessary(number, BigDecimal.class))
        .isInstanceOf(TypeMismatchException.class);
  }

  @Test
  void anEmptyDecimalBindsAsNull() {
    assertThat(binder.convertIfNecessary("", BigDecimal.class)).isNull();
  }
}
