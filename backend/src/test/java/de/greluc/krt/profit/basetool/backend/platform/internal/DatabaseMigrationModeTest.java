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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.CoreErrorCode;
import org.flywaydb.core.api.ErrorDetails;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.output.ValidateOutput;
import org.flywaydb.core.api.output.ValidateResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * Tests for {@link DatabaseMigrationMode} and its binding through {@link
 * DatabaseMigrationProperties}: how the mode is bound, and that the runtime mode validates without
 * migrating and refuses a schema that misses a migration (REQ-DATA-051).
 */
class DatabaseMigrationModeTest {

  private static final String PENDING = "Detected resolved migration not applied to database: 456.";

  @Test
  @DisplayName("an unset mode migrates, which bootRun and the test profile rely on")
  void anUnsetModeMigrates() {
    assertThat(BoundProperties.defaults(DatabaseMigrationProperties.class).migrationMode())
        .isEqualTo(DatabaseMigrationMode.MIGRATE);
  }

  @Test
  @DisplayName("binds the value the compose file sets, regardless of case")
  void bindsTheValueRegardlessOfCase() {
    assertThat(mode("validate")).isEqualTo(DatabaseMigrationMode.VALIDATE);
    assertThat(mode("Validate")).isEqualTo(DatabaseMigrationMode.VALIDATE);
    assertThat(mode("MIGRATE")).isEqualTo(DatabaseMigrationMode.MIGRATE);
  }

  @Test
  @DisplayName("refuses a value that names no mode instead of falling back to one")
  void refusesAnUnknownValue() {
    assertThatThrownBy(() -> mode("repair"))
        .isInstanceOf(BindException.class)
        .hasMessageContaining("app.database.migration-mode");
  }

  @Test
  @DisplayName("migrate applies the pending migrations")
  void migrateMigrates() {
    Flyway flyway = mock(Flyway.class);

    DatabaseMigrationMode.MIGRATE.apply(flyway);

    verify(flyway).migrate();
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  @DisplayName("migrate logs the hint of a failed migration, not its detail or context")
  void migrateLogsTheHintOfAFailureOnly(CapturedOutput output) {
    PSQLException refused =
        new PSQLException(
            new ServerErrorMessage(
                "SERROR\0C23514\0Mrefused\0DRow of a member\0HRead the runbook\0WLine 7\0\0"),
            false);
    Flyway flyway = mock(Flyway.class);
    when(flyway.migrate()).thenThrow(new FlywayException("failed", refused));

    assertThatThrownBy(() -> DatabaseMigrationMode.MIGRATE.apply(flyway))
        .isInstanceOf(FlywayException.class)
        .hasRootCause(refused);

    assertThat(output).contains("Read the runbook").doesNotContain("Row of a member", "Line 7");
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  @DisplayName("migrate logs nothing of its own for a failure without a hint")
  void migrateLogsNothingWithoutAHint(CapturedOutput output) {
    Flyway flyway = mock(Flyway.class);
    when(flyway.migrate())
        .thenThrow(
            new FlywayException(
                "failed",
                new PSQLException(new ServerErrorMessage("SERROR\0Mrefused\0\0"), false)));

    assertThatThrownBy(() -> DatabaseMigrationMode.MIGRATE.apply(flyway))
        .isInstanceOf(FlywayException.class);

    assertThat(output).doesNotContain("hint");
  }

  @Test
  @DisplayName("validate passes on a schema that holds every migration, and migrates nothing")
  void validatePassesOnACurrentSchema() {
    Flyway flyway = mock(Flyway.class);
    when(flyway.validateWithResult()).thenReturn(result(true, List.of()));

    DatabaseMigrationMode.VALIDATE.apply(flyway);

    verify(flyway, never()).migrate();
  }

  @Test
  @DisplayName("validate fails the startup on a schema behind the release and names the step")
  void validateRefusesASchemaBehindTheRelease() {
    Flyway flyway = mock(Flyway.class);
    ValidateOutput pending =
        new ValidateOutput(
            "456",
            "later",
            "V456__later.sql",
            new ErrorDetails(CoreErrorCode.VALIDATE_ERROR, PENDING));
    when(flyway.validateWithResult()).thenReturn(result(false, List.of(pending)));

    assertThatThrownBy(() -> DatabaseMigrationMode.VALIDATE.apply(flyway))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("backend-migrate")
        .hasMessageContaining(PENDING);
    verify(flyway, never()).migrate();
  }

  private static DatabaseMigrationMode mode(String value) {
    return BoundProperties.bind(DatabaseMigrationProperties.class, "migration-mode", value)
        .migrationMode();
  }

  private static ValidateResult result(boolean successful, List<ValidateOutput> invalid) {
    return new ValidateResult(
        "13.13.0",
        "PostgreSQL",
        successful ? null : new ErrorDetails(CoreErrorCode.VALIDATE_ERROR, "invalid"),
        successful,
        450,
        invalid,
        List.of());
  }
}
