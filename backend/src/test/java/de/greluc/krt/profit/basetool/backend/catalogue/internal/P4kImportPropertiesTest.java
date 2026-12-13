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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/** The size limits of the P4K import bind to the defaults REQ-P4K-002 names and refuse zero. */
class P4kImportPropertiesTest {

  private final ApplicationContextRunner context =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class))
          .withUserConfiguration(PropertiesConfiguration.class);

  @Test
  void theDefaults_areTheLimitsOfTheSpec() {
    context.run(application ->
        assertThat(application.getBean(P4kImportProperties.class))
            .isEqualTo(
                new P4kImportProperties(
                    1_000_000_000L, 256_000_000L, P4kTestCatalogues.LOADOUT_ROW_LIMIT)));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"decompressed-limit-bytes", "held-limit-bytes", "loadout-row-limit-bytes"})
  void aLimitOfZero_failsStartup(String limit) {
    context
        .withPropertyValues("krt.p4k-import." + limit + "=0")
        .run(application -> assertThat(application).hasFailed());
  }

  /** Registers the import properties and a real startup validator. */
  @Configuration
  @EnableConfigurationProperties(P4kImportProperties.class)
  static class PropertiesConfiguration {

    /**
     * Supplies bean-validation constraints during configuration binding.
     *
     * @return validator factory
     */
    @Bean
    LocalValidatorFactoryBean validator() {
      return new LocalValidatorFactoryBean();
    }
  }
}
