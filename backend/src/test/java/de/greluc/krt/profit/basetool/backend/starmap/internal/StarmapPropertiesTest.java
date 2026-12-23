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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;

/** The settings of the starmap start with the values of the spec and refuse impossible ones. */
class StarmapPropertiesTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
          .withUserConfiguration(Settings.class);

  @Test
  @DisplayName("a place belongs to a body within 100,000 km unless configured otherwise")
  void theDefaultIsThatOfTheSpec() {
    runner.run(context ->
        assertThat(context.getBean(StarmapProperties.class).grouping().maxDistanceMetres())
            .isEqualTo(100_000_000));
  }

  @Test
  @DisplayName("a distance of zero stops the start")
  void aDistanceOfZeroIsRefused() {
    runner
        .withPropertyValues("starmap.grouping.max-distance=0")
        .run(context -> assertThat(context).hasFailed());
  }

  @EnableConfigurationProperties(StarmapProperties.class)
  static class Settings {}
}
