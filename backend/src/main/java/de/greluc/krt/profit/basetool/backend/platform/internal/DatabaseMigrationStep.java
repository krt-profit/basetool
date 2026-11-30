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

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;

/**
 * The one-shot migration step (REQ-DATA-051): applies every pending migration as the login of
 * {@code spring.datasource.*}, the schema's owner role, and returns, so its process ends.
 *
 * <p>It is the only source of the context {@code DatabaseMigrationCommand} starts and carries no
 * stereotype, so the backend's component scan never registers it.
 */
@Slf4j
@RequiredArgsConstructor
public class DatabaseMigrationStep implements ApplicationRunner {

  /** Supplies the URL, user and password of the owner role's login. */
  private final Environment environment;

  /**
   * Migrates the schema with the data source properties of the environment.
   *
   * @param arguments the step's command-line arguments, which it does not read
   * @throws IllegalStateException when {@code spring.datasource.url}, {@code .username} or {@code
   *     .password} is not set
   * @throws org.flywaydb.core.api.FlywayException when a migration fails
   */
  @Override
  public void run(ApplicationArguments arguments) {
    int applied =
        DatabaseMigrations.configure()
            .dataSource(
                environment.getRequiredProperty("spring.datasource.url"),
                environment.getRequiredProperty("spring.datasource.username"),
                environment.getRequiredProperty("spring.datasource.password"))
            .load()
            .migrate()
            .migrationsExecuted;
    log.info("The migration step applied {} migration(s) (REQ-DATA-051).", applied);
  }
}
