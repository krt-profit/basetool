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

import com.zaxxer.hikari.HikariDataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/**
 * The one-shot migration step (REQ-DATA-051): applies every pending migration as the login of
 * {@code spring.datasource.*}, the schema's owner role, and returns, so its process ends.
 *
 * <p>It connects through a Hikari pool bound from {@code spring.datasource.hikari.*}, as the
 * serving backend's pool is, so the active profile's driver properties, the TLS client certificate
 * of REQ-SEC-093 among them, apply to this login as well.
 *
 * <p>It is the only source of the context {@link DatabaseMigrationCommand} starts and carries no
 * stereotype, so the backend's component scan never registers it.
 */
@Slf4j
@RequiredArgsConstructor
public class DatabaseMigrationStep implements ApplicationRunner {

  /** The prefix Spring Boot binds onto the serving backend's Hikari pool. */
  private static final String POOL_PREFIX = "spring.datasource.hikari";

  /** Supplies the owner role's URL, user and password and the pool's driver properties. */
  private final Environment environment;

  /**
   * Migrates the schema through a pool configured like the serving backend's and closes the pool.
   *
   * @param arguments the step's command-line arguments, which it does not read
   * @throws IllegalStateException when {@code spring.datasource.url}, {@code .username} or {@code
   *     .password} is not set
   * @throws org.flywaydb.core.api.FlywayException when the database refuses the login or a
   *     migration fails
   */
  @Override
  public void run(ApplicationArguments arguments) {
    String url = environment.getRequiredProperty("spring.datasource.url");
    String username = environment.getRequiredProperty("spring.datasource.username");
    String password = environment.getRequiredProperty("spring.datasource.password");
    try (HikariDataSource pool = new HikariDataSource()) {
      Binder.get(environment).bind(POOL_PREFIX, Bindable.ofInstance(pool));
      pool.setJdbcUrl(url);
      pool.setUsername(username);
      pool.setPassword(password);
      int applied =
          DatabaseMigrations.migrate(DatabaseMigrations.configure().dataSource(pool).load())
              .migrationsExecuted;
      log.info("The migration step applied {} migration(s) (REQ-DATA-051).", applied);
    }
  }
}
