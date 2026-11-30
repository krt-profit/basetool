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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.stereotype.Component;

/**
 * Tests for {@link DatabaseMigrationStep}: a step without its login refuses before it connects, and
 * the class stays invisible to the backend's component scan (REQ-DATA-051).
 */
class DatabaseMigrationStepTest {

  @Test
  @DisplayName("refuses to run without the owner role's password instead of trying another login")
  void refusesWithoutThePassword() {
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty("spring.datasource.url", "jdbc:postgresql://db-backend.invalid:1/none")
            .withProperty("spring.datasource.username", "owner");
    DatabaseMigrationStep step = new DatabaseMigrationStep(environment);

    assertThatThrownBy(() -> step.run(new DefaultApplicationArguments()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("spring.datasource.password");
  }

  @Test
  @DisplayName("carries no stereotype, so the serving backend never registers and runs it")
  void isNoComponent() {
    assertThat(AnnotatedElementUtils.hasAnnotation(DatabaseMigrationStep.class, Component.class))
        .isFalse();
  }
}
