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

package de.greluc.krt.profit.basetool.backend.platform.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link DatabaseMigrationCommand}: only the first argument selects the migration step,
 * and the generated {@code backend-migrate} unit passes it before every start of the backend
 * (REQ-DATA-051).
 */
class DatabaseMigrationCommandTest {

  private static final Path UNITS = Path.of("../quadlet/systemd");

  @Test
  @DisplayName("the first argument migrate selects the step, with or without properties after it")
  void theFirstArgumentSelectsTheStep() {
    assertThat(DatabaseMigrationCommand.isRequested(new String[] {"migrate"})).isTrue();
    assertThat(
            DatabaseMigrationCommand.isRequested(
                new String[] {"migrate", "--spring.datasource.username=owner"}))
        .isTrue();
  }

  @Test
  @DisplayName("any other command line starts the backend that serves requests")
  void anyOtherCommandLineServesRequests() {
    assertThat(DatabaseMigrationCommand.isRequested(new String[0])).isFalse();
    assertThat(DatabaseMigrationCommand.isRequested(new String[] {"--spring.profiles.active=prod"}))
        .isFalse();
    assertThat(DatabaseMigrationCommand.isRequested(new String[] {"--debug", "migrate"})).isFalse();
    assertThat(DatabaseMigrationCommand.isRequested(new String[] {"MIGRATE"})).isFalse();
  }

  @Test
  @DisplayName("the generated one-shot unit passes the argument, and the backend unit requires it")
  void theUnitsRunTheStepBeforeTheBackend() throws IOException {
    List<String> migrate = Files.readAllLines(UNITS.resolve("backend-migrate.container"));
    List<String> backend = Files.readAllLines(UNITS.resolve("backend.container"));

    assertThat(migrate)
        .contains("Exec=" + DatabaseMigrationCommand.ARGUMENT, "Type=oneshot")
        .noneMatch(line -> line.startsWith("RemainAfterExit="))
        .anyMatch(line -> line.startsWith("Image=") && line.contains("/basetool-backend:"));
    assertThat(backend)
        .anyMatch(line -> line.startsWith("Requires=") && line.contains("backend-migrate.service"))
        .anyMatch(line -> line.startsWith("After=") && line.contains("backend-migrate.service"));
  }
}
