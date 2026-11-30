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
 * Publishes {@code basetool_database_login_owns_schema}, which tells whether the backend's database
 * login may act as the owner of its database, the {@code public} schema or an object in it
 * (REQ-DATA-051).
 *
 * <p>The answer is read once at startup: the login is fixed for the life of the process. Membership
 * in an owner role counts as ownership, and so does a superuser, which may act as every role.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DatabaseLoginOwnershipMetric {

  /** Reads whether the session's role is, or is a member of, one of those owners. */
  static final String OWNERSHIP_QUERY =
      """
      SELECT pg_catalog.pg_has_role(current_user, d.datdba, 'MEMBER')
          OR EXISTS (SELECT FROM pg_catalog.pg_namespace n
                      WHERE n.nspname = 'public'
                        AND pg_catalog.pg_has_role(current_user, n.nspowner, 'MEMBER'))
          OR EXISTS (SELECT FROM pg_catalog.pg_class c
                       JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
                      WHERE n.nspname = 'public'
                        AND pg_catalog.pg_has_role(current_user, c.relowner, 'MEMBER'))
        FROM pg_catalog.pg_database d
       WHERE d.datname = pg_catalog.current_database()
      """;

  /** Runs the read on the application's data source, with the backend's login. */
  private final JdbcTemplate jdbcTemplate;

  /** Registry the gauge is published to. */
  private final MeterRegistry registry;

  /** Whether the login may act as an owner, as {@link #register()} read it; false before. */
  private boolean ownsSchema;

  /**
   * Reads whether the login may act as an owner, registers the gauge with it as a constant and logs
   * a warning while it may.
   *
   * <p>Runs once the application is ready, so a context refresh alone, like the image's AOT
   * training run, needs no database.
   *
   * @throws org.springframework.dao.DataAccessException when the database cannot be read, which
   *     fails the startup the way the schema validation on the same data source would
   */
  @EventListener(ApplicationReadyEvent.class)
  public void register() {
    ownsSchema = Boolean.TRUE.equals(jdbcTemplate.queryForObject(OWNERSHIP_QUERY, Boolean.class));
    Gauge.builder(
            MetricNames.DATABASE_LOGIN_OWNS_SCHEMA, this, metric -> metric.ownsSchema ? 1.0d : 0.0d)
        .description(
            "1 while the backend's database login may act as the owner of its database, schema or"
                + " an object in it, 0 while it is the runtime role that owns nothing.")
        .register(registry);
    if (ownsSchema) {
      log.warn(
          "The backend's database login may change or drop its schema; "
              + "basetool_database_login_owns_schema reports 1 (REQ-DATA-051).");
    } else {
      log.info("The backend's database login owns nothing of its schema.");
    }
  }
}
