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
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/**
 * The public catalogue's properties (REQ-CATX-017): the limits default to 120 per network and
 * minute, 1200 per minute and 50 transfers per day, a switched-on route needs a pseudonym key of at
 * least 32 characters, every limit is bounded, and the key never shows in {@code toString()}.
 */
class ExchangePublicCatalogPropertiesTest {

  private static final String KEY = "test-only-public-catalogue-key32";

  private static ValidatorFactory factory;
  private static Validator validator;

  @BeforeAll
  static void startValidator() {
    factory = Validation.buildDefaultValidatorFactory();
    validator = factory.getValidator();
  }

  @AfterAll
  static void closeValidator() {
    factory.close();
  }

  @Test
  void theLimitsDefaultToTheDecidedValues() {
    ExchangePublicCatalogProperties properties = bind(Map.of());

    assertThat(properties.enabled()).isFalse();
    assertThat(properties.perIpPerMinute()).isEqualTo(120);
    assertThat(properties.globalPerMinute()).isEqualTo(1200);
    assertThat(properties.transfersPerDay()).isEqualTo(50);
    assertThat(violations(properties)).isEmpty();
  }

  @Test
  void aSwitchedOnRouteNeedsAKeyOfThirtyTwoCharacters() {
    assertThat(violations(bind(Map.of("enabled", "true")))).containsExactly("pseudonymKeyUsable");
    assertThat(violations(bind(Map.of("enabled", "true", "pseudonym-key", KEY.substring(1)))))
        .containsExactly("pseudonymKeyUsable");
    assertThat(violations(bind(Map.of("enabled", "true", "pseudonym-key", " ".repeat(40)))))
        .containsExactly("pseudonymKeyUsable");
    assertThat(violations(bind(Map.of("enabled", "true", "pseudonym-key", KEY)))).isEmpty();
  }

  @Test
  void everyLimitIsAtLeastOneAndBounded() {
    assertThat(violations(new ExchangePublicCatalogProperties(false, null, 0, 0, 0)))
        .containsExactlyInAnyOrder("perIpPerMinute", "globalPerMinute", "transfersPerDay");
    assertThat(
            violations(
                new ExchangePublicCatalogProperties(
                    false,
                    null,
                    ExchangePublicCatalogProperties.MAX_PER_MINUTE + 1,
                    ExchangePublicCatalogProperties.MAX_PER_MINUTE + 1,
                    ExchangePublicCatalogProperties.MAX_TRANSFERS_PER_DAY + 1)))
        .containsExactlyInAnyOrder("perIpPerMinute", "globalPerMinute", "transfersPerDay");
  }

  @Test
  void theKeyNeverShowsInToString() {
    ExchangePublicCatalogProperties properties =
        new ExchangePublicCatalogProperties(true, KEY, 120, 1200, 50);

    assertThat(properties.toString()).doesNotContain(KEY).contains("pseudonymKey=<redacted>");
  }

  /**
   * Binds the properties from {@code app.exchange.public-catalog.*} values.
   *
   * @param values the values below the prefix
   * @return the bound properties
   */
  private static ExchangePublicCatalogProperties bind(Map<String, String> values) {
    Map<String, String> prefixed =
        values.entrySet().stream()
            .collect(
                Collectors.toMap(
                    entry -> "app.exchange.public-catalog." + entry.getKey(), Map.Entry::getValue));
    return new Binder(new MapConfigurationPropertySource(prefixed))
        .bindOrCreate("app.exchange.public-catalog", ExchangePublicCatalogProperties.class);
  }

  /**
   * Returns the property paths that break a constraint.
   *
   * @param properties the properties
   * @return the paths
   */
  private static Set<String> violations(ExchangePublicCatalogProperties properties) {
    return validator.validate(properties).stream()
        .map(ConstraintViolation::getPropertyPath)
        .map(Object::toString)
        .collect(Collectors.toSet());
  }
}
