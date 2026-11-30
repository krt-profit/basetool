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

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.jetbrains.annotations.NotNull;

/**
 * The one Flyway configuration of the backend's schema, shared by the in-process migration, the
 * runtime validation and the one-shot migration step (REQ-DATA-051).
 */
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
}
