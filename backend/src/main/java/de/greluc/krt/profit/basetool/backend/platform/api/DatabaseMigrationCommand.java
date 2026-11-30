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

import de.greluc.krt.profit.basetool.backend.platform.internal.DatabaseMigrationStep;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * The backend's one-shot migration step as a command (REQ-DATA-051): started with the first
 * argument {@value #ARGUMENT}, the backend process migrates its schema as the owner role and ends
 * instead of serving requests.
 */
public final class DatabaseMigrationCommand {

  /** The first command-line argument that selects the migration step. */
  public static final String ARGUMENT = "migrate";

  private DatabaseMigrationCommand() {}

  /**
   * Tells whether a command line asks for the migration step.
   *
   * @param args the process's command-line arguments
   * @return {@code true} when the first argument is {@value #ARGUMENT}
   */
  public static boolean isRequested(@NotNull String[] args) {
    return args.length > 0 && ARGUMENT.equals(args[0]);
  }

  /**
   * Runs the migration step in a context that holds nothing else, closes it and returns the exit
   * code of the process.
   *
   * @param args the arguments after {@value #ARGUMENT}, read as Spring Boot command-line properties
   * @return {@code 0} once every pending migration is applied
   * @throws IllegalStateException when a data source property is missing; Spring Boot has logged it
   *     and closed the context
   * @throws org.flywaydb.core.api.FlywayException when a migration fails, logged and closed alike
   */
  public static int run(@NotNull String... args) {
    return SpringApplication.exit(
        new SpringApplicationBuilder(DatabaseMigrationStep.class)
            .web(WebApplicationType.NONE)
            .bannerMode(Banner.Mode.OFF)
            .run(args));
  }
}
