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

package de.greluc.krt.profit.basetool.ingest.assembly;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.ingest.config.ExchangeCatalogAccessProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** Tests that production never starts without a catalogue pseudonym key (REQ-CATX-014). */
class CatalogPseudonymKeyGuardTest {

  private static final String KEY = "test-key-test-key-test-key-test-key-test";

  private static CatalogPseudonymKeyGuard guard(String key, String... profiles) {
    MockEnvironment environment = new MockEnvironment();
    environment.setActiveProfiles(profiles);
    return new CatalogPseudonymKeyGuard(environment, new ExchangeCatalogAccessProperties(key));
  }

  @Test
  void prodWithoutAKeyRefusesToStart() {
    assertThatThrownBy(guard("", "prod")::afterPropertiesSet)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY");
  }

  @Test
  void prodWithAShortKeyRefusesToStart() {
    assertThatThrownBy(guard("x".repeat(31), "prod")::afterPropertiesSet)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageNotContaining("x".repeat(31));
  }

  @Test
  void prodWithALongEnoughKeyStarts() {
    assertThatCode(guard(KEY, "prod")::afterPropertiesSet).doesNotThrowAnyException();
  }

  @Test
  void devAndTestStartWithoutAKey() {
    assertThatCode(guard("", "dev")::afterPropertiesSet).doesNotThrowAnyException();
    assertThatCode(guard("", "test")::afterPropertiesSet).doesNotThrowAnyException();
  }
}
