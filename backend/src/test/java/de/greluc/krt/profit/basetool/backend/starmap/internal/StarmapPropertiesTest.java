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

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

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

  @Test
  @DisplayName("ten points and sixty measurements a minute are the defaults of the spec")
  void theMeasuringDefaultsAreThoseOfTheSpec() {
    runner.run(context ->
        assertThat(context.getBean(StarmapProperties.class).measure())
            .isEqualTo(new StarmapProperties.Measure(10, 60)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"starmap.measure.max-points=1", "starmap.measure.budget=0"})
  @DisplayName("a limit that lets nobody measure stops the start")
  void aLimitThatLetsNobodyMeasureIsRefused(String property) {
    runner.withPropertyValues(property).run(context -> assertThat(context).hasFailed());
  }

  @Test
  @DisplayName("the environment variables of the compose file set the limits of measuring")
  void theEnvironmentSetsTheLimits() {
    runner
        .withInitializer(context ->
            context
                .getEnvironment()
                .getPropertySources()
                .addFirst(
                    new SystemEnvironmentPropertySource(
                        StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                        Map.of("STARMAP_MEASURE_MAX_POINTS", "4", "STARMAP_MEASURE_BUDGET", "7"))))
        .run(context ->
            assertThat(context.getBean(StarmapProperties.class).measure())
                .isEqualTo(new StarmapProperties.Measure(4, 7)));
  }

  @Test
  @DisplayName("the settings lower the ten points of the request and never raise them")
  void theSettingsNeverRaiseThePoints() {
    runner
        .withPropertyValues("starmap.measure.max-points=11")
        .run(context -> assertThat(context).hasFailed());
    runner
        .withPropertyValues("starmap.measure.max-points=3")
        .run(context ->
            assertThat(context.getBean(StarmapProperties.class).measure().maxPoints())
                .isEqualTo(3));
  }

  @EnableConfigurationProperties(StarmapProperties.class)
  static class Settings {}
}
