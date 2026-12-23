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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Bean Validation tests for the sale amount of {@link InventoryItemBookOutDto} (REQ-INV-027). */
class InventoryItemBookOutDtoValidationTest {

  private static ValidatorFactory factory;
  private static Validator validator;

  @BeforeAll
  static void initValidator() {
    factory = Validation.buildDefaultValidatorFactory();
    validator = factory.getValidator();
  }

  @AfterAll
  static void closeFactory() {
    factory.close();
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"0", "500", "500.00", "1234.5678", "5E+2", "999999999999999"})
  void aSaleAmountTheLedgerCanHoldIsAccepted(String sellAmount) {
    assertThat(refusedFields(sellAmount)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"-1", "1000000000000000", "0.00001", "1E+10000000", "1E-10000000", "0E-10000000"})
  void aSaleAmountTheLedgerCannotHoldIsRefused(String sellAmount) {
    assertThat(refusedFields(sellAmount)).containsOnly("sellAmount");
  }

  private static List<String> refusedFields(String sellAmount) {
    BigDecimal amount = sellAmount == null ? null : new BigDecimal(sellAmount);
    InventoryItemBookOutDto sale =
        new InventoryItemBookOutDto(
            1.0, null, null, CheckoutType.SELL, "TDD", amount, 1L, null, null, null, null);
    return validator.validate(sale).stream()
        .map(violation -> violation.getPropertyPath().toString())
        .toList();
  }
}
