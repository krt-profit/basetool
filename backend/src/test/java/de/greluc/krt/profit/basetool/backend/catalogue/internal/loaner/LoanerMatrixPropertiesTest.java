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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The read takes article 360003093114 weekly with a spread of twelve hours (REQ-HANGAR-024). */
class LoanerMatrixPropertiesTest {

  private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

  @Test
  void theDefaultsReadTheRsiArticleWeeklyWithTwelveHoursOfSpread() {
    LoanerMatrixProperties defaults = BoundProperties.defaults(LoanerMatrixProperties.class);

    assertThat(defaults.articleId()).isEqualTo("360003093114");
    assertThat(defaults.interval()).isEqualTo(Duration.ofDays(7));
    assertThat(defaults.spread()).isEqualTo(Duration.ofHours(12));
    assertThat(defaults.schedulerEnabled()).isTrue();
    assertThat(validator.validate(defaults)).isEmpty();
  }

  @Test
  void bothScheduleSettingsCanBeConfigured() {
    LoanerMatrixProperties bound =
        BoundProperties.bind(
            LoanerMatrixProperties.class, Map.of("interval", "P14D", "spread", "PT6H"));

    assertThat(bound.interval()).isEqualTo(Duration.ofDays(14));
    assertThat(bound.spread()).isEqualTo(Duration.ofHours(6));
  }

  @Test
  void aSpreadOfHalfTheIntervalOrMoreIsRefused() {
    assertThat(validator.validate(properties("1", Duration.ofDays(1), Duration.ofHours(12))))
        .isNotEmpty();
    assertThat(validator.validate(properties("1", Duration.ofDays(1), Duration.ofHours(11))))
        .isEmpty();
  }

  @Test
  void anIntervalBelowOneHourOrANegativeSpreadIsRefused() {
    assertThat(validator.validate(properties("1", Duration.ofMinutes(59), Duration.ZERO)))
        .isNotEmpty();
    assertThat(validator.validate(properties("1", Duration.ofDays(7), Duration.ofSeconds(-1))))
        .isNotEmpty();
  }

  @Test
  void anArticleIdOtherThanDigitsIsRefused() {
    assertThat(validator.validate(properties("../evil", Duration.ofDays(7), Duration.ZERO)))
        .isNotEmpty();
    assertThat(validator.validate(properties("", Duration.ofDays(7), Duration.ZERO))).isNotEmpty();
  }

  private static LoanerMatrixProperties properties(
      String articleId, Duration interval, Duration spread) {
    return new LoanerMatrixProperties(articleId, interval, spread, true);
  }
}
