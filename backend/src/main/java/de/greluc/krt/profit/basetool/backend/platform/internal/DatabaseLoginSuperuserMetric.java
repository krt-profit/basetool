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

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes {@code basetool_database_login_superuser}, which tells whether the backend's database
 * login carries PostgreSQL's superuser attribute (REQ-DATA-050).
 *
 * <p>The attribute is read once at startup: the login is fixed for the life of the process.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DatabaseLoginSuperuserMetric {

  /** Reads the superuser attribute of the session's own role. */
  static final String SUPERUSER_QUERY =
      "SELECT rolsuper FROM pg_catalog.pg_roles WHERE rolname = current_user";

  /** Runs the read on the application's data source, with the backend's login. */
  private final JdbcTemplate jdbcTemplate;

  /** Registry the gauge is published to. */
  private final MeterRegistry registry;

  /** Whether the login is a superuser, as read by {@link #register()}; {@code false} before it. */
  private boolean superuser;

  /**
   * Reads the login's superuser attribute, registers the gauge with it as a constant and logs a
   * warning while it is set.
   *
   * <p>Runs once the application is ready, so a context refresh alone, like the image's AOT
   * training run, needs no database.
   *
   * @throws org.springframework.dao.DataAccessException when the database cannot be read, which
   *     fails the startup the way the migration on the same data source would
   */
  @EventListener(ApplicationReadyEvent.class)
  public void register() {
    superuser = Boolean.TRUE.equals(jdbcTemplate.queryForObject(SUPERUSER_QUERY, Boolean.class));
    Gauge.builder(
            MetricNames.DATABASE_LOGIN_SUPERUSER, this, metric -> metric.superuser ? 1.0d : 0.0d)
        .description(
            "1 while the backend's database login is a PostgreSQL superuser, 0 while it is not.")
        .register(registry);
    if (superuser) {
      log.warn(
          "The backend's database login is a PostgreSQL superuser; "
              + "basetool_database_login_superuser reports 1 (REQ-DATA-050).");
    } else {
      log.info("The backend's database login is not a superuser.");
    }
  }
}
