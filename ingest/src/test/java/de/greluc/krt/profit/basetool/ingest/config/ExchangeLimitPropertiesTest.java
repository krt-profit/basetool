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

package de.greluc.krt.profit.basetool.ingest.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The catalogue limits' bounds (REQ-CATX-014). */
class ExchangeLimitPropertiesTest {

  private ValidatorFactory factory;
  private Validator validator;

  @BeforeEach
  void setUp() {
    factory = Validation.buildDefaultValidatorFactory();
    validator = factory.getValidator();
  }

  @AfterEach
  void tearDown() {
    factory.close();
  }

  @Test
  void theDefaultsAreValid() {
    assertThat(validator.validate(limits(60, 600, 10, 500))).isEmpty();
  }

  @Test
  void aMemberBudgetAboveItsClientsIsRefused() {
    Set<ConstraintViolation<ExchangeLimitProperties>> violations =
        validator.validate(limits(601, 600, 10, 500));

    assertThat(violations)
        .extracting(violation -> violation.getPropertyPath().toString())
        .containsOnly("catalogMemberWithinClient");
  }

  @Test
  void aResolveBlockOutsideOneToFiveHundredIsRefused() {
    assertThat(validator.validate(limits(60, 600, 10, 0))).isNotEmpty();
    assertThat(validator.validate(limits(60, 600, 10, 501))).isNotEmpty();
  }

  @Test
  void aZeroTransferCapIsRefused() {
    assertThat(validator.validate(limits(60, 600, 0, 500))).isNotEmpty();
  }

  /**
   * Builds the limits with the general defaults and the given catalogue limits.
   *
   * @param memberPerMinute catalogue requests per minute per member
   * @param clientPerMinute catalogue requests per minute per client
   * @param transfersPerDay catalogue transfers per day
   * @param refsPerTransfer resolve references per transfer
   * @return the limits
   */
  private static ExchangeLimitProperties limits(
      int memberPerMinute, int clientPerMinute, int transfersPerDay, int refsPerTransfer) {
    return new ExchangeLimitProperties(
        120,
        1200,
        500,
        10,
        50000,
        600,
        100000,
        memberPerMinute,
        clientPerMinute,
        transfersPerDay,
        refsPerTransfer,
        300);
  }
}
