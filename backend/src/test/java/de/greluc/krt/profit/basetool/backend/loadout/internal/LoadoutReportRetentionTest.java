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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** The daily cleanup deletes what was closed long ago and nothing open (REQ-LOADOUT-049). */
@SpringBootTest
@Transactional
class LoadoutReportRetentionTest {

  private static final Instant NOW = Instant.parse("2030-06-01T12:00:00Z");
  private static final Duration MAX_AGE = Duration.ofDays(90);

  @Autowired private LoadoutReportRetentionService service;
  @Autowired private LoadoutShareReportRepository reports;
  @Autowired private LoadoutValueReportRepository values;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationContext context;

  @Test
  void theCleanup_deletesAReportClosed91DaysAgo_andNoOpenOne() {
    ReportableShare share = ReportableShare.of(context);
    UUID old = closed(share, 91);
    UUID young = closed(share, 89);
    UUID oldValue = closedValue(share, 91);
    UUID youngValue = closedValue(share, 89);
    share.report(share.member("open"), null);
    jdbc.update(
        "UPDATE loadout_share_report SET reported_at = ? WHERE closed_at IS NULL",
        NOW.minus(Duration.ofDays(400)).atOffset(ZoneOffset.UTC));

    new LoadoutReportRetentionTask(
            service,
            new TaskMetrics(new SimpleMeterRegistry()),
            new LoadoutProperties(
                10, new LoadoutProperties.ReportRetention(true, MAX_AGE, Duration.ofHours(24))),
            Clock.fixed(NOW, ZoneOffset.UTC))
        .deleteExpiredReports();

    assertThat(exists(old)).isFalse();
    assertThat(exists(young)).isTrue();
    assertThat(values.existsById(oldValue)).isFalse();
    assertThat(values.existsById(youngValue)).isTrue();
    assertThat(reports.countByLoadoutIdAndClosedAtIsNull(share.loadout())).isEqualTo(1);
    assertThat(cleanups()).containsExactly("reports=2");

    assertThat(service.deleteClosedBefore(NOW.minus(MAX_AGE))).isZero();
    assertThat(cleanups()).hasSize(1);
  }

  private UUID closed(ReportableShare share, int daysAgo) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO loadout_share_report
            (id, loadout_id, reported_name, ship_type_name, owner_id, reported_at, closed_at, outcome)
        VALUES (?, ?, 'Escort', 'Gladius', ?, ?, ?, 'REJECTED')
        """,
        id,
        share.loadout(),
        share.owner().getId(),
        NOW.minus(Duration.ofDays(daysAgo + 1L)).atOffset(ZoneOffset.UTC),
        NOW.minus(Duration.ofDays(daysAgo)).atOffset(ZoneOffset.UTC));
    return id;
  }

  private UUID closedValue(ReportableShare share, int daysAgo) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO loadout_value_report
            (id, ship_type_id, ship_type_name, value_kind, build_version, formula_version,
             calculated, shown, setup, reporter_id, reported_at, closed_at, outcome)
        VALUES (?, ?, 'Gladius', 'ALPHA', '4.4.0-live.1', 1, 24, 30,
                '{"parts": [], "assignments": {}}', ?, ?, ?, 'REJECTED')
        """,
        id,
        UUID.randomUUID(),
        share.owner().getId(),
        NOW.minus(Duration.ofDays(daysAgo + 1L)).atOffset(ZoneOffset.UTC),
        NOW.minus(Duration.ofDays(daysAgo)).atOffset(ZoneOffset.UTC));
    return id;
  }

  private boolean exists(UUID id) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM loadout_share_report WHERE id = ?)", Boolean.class, id));
  }

  private List<String> cleanups() {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = 'LOADOUT_REPORT_CLEANUP_FINISHED'",
        String.class);
  }
}
