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
 * Tests for {@link DatabaseLoginSuperuserMetric}: the gauge reports the login's superuser attribute
 * as read once, under the documented name, and a failed read fails the startup.
 */
class DatabaseLoginSuperuserMetricTest {

  private SimpleMeterRegistry registry;
  private JdbcTemplate jdbcTemplate;
  private DatabaseLoginSuperuserMetric metric;

  @BeforeEach
  void setUp() {
    registry = new SimpleMeterRegistry();
    jdbcTemplate = mock(JdbcTemplate.class);
    metric = new DatabaseLoginSuperuserMetric(jdbcTemplate, registry);
  }

  private void loginIsSuperuser(Boolean answer) {
    when(jdbcTemplate.queryForObject(DatabaseLoginSuperuserMetric.SUPERUSER_QUERY, Boolean.class))
        .thenReturn(answer);
  }

  private double gaugeValue() {
    Gauge gauge = registry.find(MetricNames.DATABASE_LOGIN_SUPERUSER).gauge();
    assertThat(gauge).as("the gauge must be registered").isNotNull();
    return gauge.value();
  }

  @Test
  @DisplayName("reports 1 while the login is a superuser")
  void reportsOneForASuperuser() {
    loginIsSuperuser(true);

    metric.register();

    assertThat(gaugeValue()).isEqualTo(1.0d);
  }

  @Test
  @DisplayName("reports 0 while the login is an ordinary role")
  void reportsZeroForAnOrdinaryRole() {
    loginIsSuperuser(false);

    metric.register();

    assertThat(gaugeValue()).isEqualTo(0.0d);
  }

  @Test
  @DisplayName("reports 0 when pg_roles knows no row for the login")
  void reportsZeroWithoutAnAnswer() {
    loginIsSuperuser(null);

    metric.register();

    assertThat(gaugeValue()).isEqualTo(0.0d);
  }

  @Test
  @DisplayName("asks pg_roles for the session's own role")
  void readsTheSessionsOwnRole() {
    assertThat(DatabaseLoginSuperuserMetric.SUPERUSER_QUERY)
        .contains("pg_catalog.pg_roles")
        .contains("rolsuper")
        .contains("current_user");
  }

  @Test
  @DisplayName("publishes under the name DatabaseLoginSuperuser alerts on")
  void usesTheDocumentedName() {
    loginIsSuperuser(true);

    metric.register();

    assertThat(MetricNames.DATABASE_LOGIN_SUPERUSER)
        .as("Prometheus renders it as basetool_database_login_superuser, the alert's series")
        .isEqualTo("basetool.database.login.superuser");
    assertThat(registry.find("basetool.database.login.superuser").gauges()).hasSize(1);
  }

  @Test
  @DisplayName("lets a failed read fail the startup instead of publishing a guess")
  void aFailedReadPropagates() {
    when(jdbcTemplate.queryForObject(DatabaseLoginSuperuserMetric.SUPERUSER_QUERY, Boolean.class))
        .thenThrow(new DataAccessResourceFailureException("database down"));

    assertThatThrownBy(metric::register).isInstanceOf(DataAccessResourceFailureException.class);
    assertThat(registry.find(MetricNames.DATABASE_LOGIN_SUPERUSER).gauge()).isNull();
  }
}
