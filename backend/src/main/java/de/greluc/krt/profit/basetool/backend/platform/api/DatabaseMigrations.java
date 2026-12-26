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

import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.core.api.output.MigrateResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

/**
 * The one Flyway configuration of the backend's schema, shared by the in-process migration, the
 * runtime validation and the one-shot migration step (REQ-DATA-051).
 */
@Slf4j
public final class DatabaseMigrations {

  /** Where the migrations lie on the class path. */
  public static final String LOCATION = "classpath:db/migration";

  private DatabaseMigrations() {}

  /**
   * Starts the configuration every migration and validation of the schema shares: the migrations of
   * {@link #LOCATION}, and a baseline for a schema that has no history table yet.
   *
   * @return a configuration the caller completes with its data source
   */
  @NotNull
  public static FluentConfiguration configure() {
    return Flyway.configure().locations(LOCATION).baselineOnMigrate(true);
  }

  /**
   * Applies every pending migration and logs the hint of one that fails, which the driver's message
   * leaves out together with the row values of the detail (REQ-OBS-004).
   *
   * @param flyway the schema's Flyway, logged in as the schema's owner
   * @return what was applied
   * @throws FlywayException when a migration fails
   */
  @NotNull
  public static MigrateResult migrate(@NotNull Flyway flyway) {
    try {
      return flyway.migrate();
    } catch (FlywayException failure) {
      String hint = hintOf(failure);
      if (hint != null) {
        log.error("The failed migration's hint: {}", hint);
      }
      throw failure;
    }
  }

  /**
   * Finds the hint PostgreSQL sent with the error behind a failure.
   *
   * @param failure the failure
   * @return the hint, or {@code null} when the error has none or did not come from the server
   */
  @Nullable
  private static String hintOf(@NotNull Throwable failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof PSQLException refused) {
        ServerErrorMessage error = refused.getServerErrorMessage();
        return error == null ? null : error.getHint();
      }
    }
    return null;
  }
}
