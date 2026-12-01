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
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Tests for {@link DatabaseLoginOwnershipMetric}: the gauge reports, as read once, whether the
 * login may act as an owner, under the documented name, and a failed read fails the startup.
 */
class DatabaseLoginOwnershipMetricTest {

  private SimpleMeterRegistry registry;
  private JdbcTemplate jdbcTemplate;
  private DatabaseLoginOwnershipMetric metric;

  @BeforeEach
  void setUp() {
    registry = new SimpleMeterRegistry();
    jdbcTemplate = mock(JdbcTemplate.class);
    metric = new DatabaseLoginOwnershipMetric(jdbcTemplate, registry);
  }

  private void loginOwnsSchema(Boolean answer) {
    when(jdbcTemplate.queryForObject(DatabaseLoginOwnershipMetric.OWNERSHIP_QUERY, Boolean.class))
        .thenReturn(answer);
  }

  private double gaugeValue() {
    Gauge gauge = registry.find(MetricNames.DATABASE_LOGIN_OWNS_SCHEMA).gauge();
    assertThat(gauge).as("the gauge must be registered").isNotNull();
    return gauge.value();
  }

  @Test
  @DisplayName("reports 1 while the login may act as an owner")
  void reportsOneForAnOwner() {
    loginOwnsSchema(true);

    metric.register();

    assertThat(gaugeValue()).isEqualTo(1.0d);
  }

  @Test
  @DisplayName("reports 0 while the login is the runtime role that owns nothing")
  void reportsZeroForTheRuntimeRole() {
    loginOwnsSchema(false);

    metric.register();

    assertThat(gaugeValue()).isEqualTo(0.0d);
  }

  @Test
  @DisplayName("reports 0 when the catalog returns no row")
  void reportsZeroWithoutAnAnswer() {
    loginOwnsSchema(null);

    metric.register();

    assertThat(gaugeValue()).isEqualTo(0.0d);
  }

  @Test
  @DisplayName("asks about the database, the public schema and every relation in it")
  void readsEveryOwnerTheLoginCouldActAs() {
    assertThat(DatabaseLoginOwnershipMetric.OWNERSHIP_QUERY)
        .contains("pg_catalog.pg_has_role(current_user, d.datdba, 'MEMBER')")
        .contains("n.nspowner")
        .contains("c.relowner")
        .contains("n.nspname = 'public'")
        .contains("pg_catalog.current_database()");
  }

  @Test
  @DisplayName("publishes under the name DatabaseLoginOwnsSchema alerts on")
  void usesTheDocumentedName() {
    loginOwnsSchema(true);

    metric.register();

    assertThat(MetricNames.DATABASE_LOGIN_OWNS_SCHEMA)
        .as("Prometheus renders it as basetool_database_login_owns_schema, the alert's series")
        .isEqualTo("basetool.database.login.owns.schema");
    assertThat(registry.find("basetool.database.login.owns.schema").gauges()).hasSize(1);
  }

  @Test
  @DisplayName("lets a failed read fail the startup instead of publishing a guess")
  void aFailedReadPropagates() {
    when(jdbcTemplate.queryForObject(DatabaseLoginOwnershipMetric.OWNERSHIP_QUERY, Boolean.class))
        .thenThrow(new DataAccessResourceFailureException("database down"));

    assertThatThrownBy(metric::register).isInstanceOf(DataAccessResourceFailureException.class);
    assertThat(registry.find(MetricNames.DATABASE_LOGIN_OWNS_SCHEMA).gauge()).isNull();
  }
}
