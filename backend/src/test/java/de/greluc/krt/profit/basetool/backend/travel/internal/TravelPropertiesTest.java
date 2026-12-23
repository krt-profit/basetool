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

package de.greluc.krt.profit.basetool.backend.travel.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** The settings of the travel module and what startup refuses. */
class TravelPropertiesTest {

  private final ApplicationContextRunner startup =
      new ApplicationContextRunner().withUserConfiguration(BoundTravelProperties.class);

  @Test
  @DisplayName("a geometry is read again after fifteen minutes at the latest")
  void theGeometryAgeDefaultsToFifteenMinutes() {
    assertThat(BoundProperties.defaults(TravelProperties.class).geometry().maxAge())
        .isEqualTo(Duration.ofMinutes(15));
  }

  @Test
  @DisplayName("a jump has ten seconds for alignment and calibration")
  void theAlignmentDefaultsToTenSeconds() {
    assertThat(BoundProperties.defaults(TravelProperties.class).time().alignment())
        .isEqualTo(Duration.ofSeconds(10));
  }

  @Test
  @DisplayName("a jump tunnel costs five minutes")
  void theCrossingDefaultsToFiveMinutes() {
    assertThat(BoundProperties.defaults(TravelProperties.class).time().crossing())
        .isEqualTo(Duration.ofMinutes(5));
  }

  @Test
  @DisplayName("startup refuses a negative tunnel time")
  void startupRefusesANegativeCrossing() {
    startup
        .withPropertyValues("travel.time.crossing=-1s")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  @DisplayName("startup refuses a negative alignment allowance")
  void startupRefusesANegativeAlignment() {
    startup
        .withPropertyValues("travel.time.alignment=-1s")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  @DisplayName("startup refuses an age that would read the data on every call")
  void startupRefusesAZeroAge() {
    startup
        .withPropertyValues("travel.geometry.max-age=0s")
        .run(context -> assertThat(context).hasFailed());
  }

  /** Binds the properties the way the application does. */
  @EnableConfigurationProperties(TravelProperties.class)
  static class BoundTravelProperties {}
}
