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

package de.greluc.krt.profit.basetool.backend.migration;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Verifies that an upgrade keeps a kind's {@code UNMATCHED} report rows only under the latest run
 * that read the kind completely, and every other report row (REQ-P4K-014).
 */
@Testcontainers
class V517P4kUnmatchedRowsMigrationTest {
  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
          DockerImageName.parse(TestImages.POSTGRES).asCompatibleSubstituteFor("postgres"));

  private static final Instant FIRST = Instant.parse("2026-11-09T13:00:00Z");
  private static final Instant SECOND = Instant.parse("2026-11-18T14:00:00Z");
  private static final Instant THIRD = Instant.parse("2026-12-02T11:00:00Z");

  @Test
  void onlyALaterCompleteRunOfTheSameKindReplacesAnUnmatchedRow() {
    var dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(dataSource).target("516").load().migrate();
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    UUID first = run(jdbc, FIRST, 1, "COMPLETE", "PARTIAL");
    UUID second = run(jdbc, SECOND, 2, "COMPLETE", "PARTIAL");
    UUID third = run(jdbc, THIRD, 3, "PARTIAL", "PARTIAL");
    change(jdbc, first, "ITEM", "UNMATCHED");
    UUID addedItem = change(jdbc, first, "ITEM", "ADDED");
    UUID partialShip = change(jdbc, first, "SHIP", "UNMATCHED");
    UUID latestCompleteItem = change(jdbc, second, "ITEM", "UNMATCHED");
    UUID secondShip = change(jdbc, second, "SHIP", "UNMATCHED");
    UUID partialItem = change(jdbc, third, "ITEM", "UNMATCHED");

    Flyway.configure().dataSource(dataSource).target("517").load().migrate();

    assertThat(jdbc.queryForList("SELECT id FROM p4k_import_change", UUID.class))
        .containsExactlyInAnyOrder(
            addedItem, partialShip, latestCompleteItem, secondShip, partialItem);
  }

  private static UUID run(
      JdbcTemplate jdbc, Instant appliedAt, long change, String item, String ship) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO p4k_import_run (id, channel, build_branch, build_version, change_number,
                                    build_id, created_by, applied_at)
        VALUES (?, 'LIVE', 'sc-alpha-4.5.0', '4.5.0', ?, 'build', ?, ?)
        """,
        id,
        change,
        UUID.randomUUID(),
        Timestamp.from(appliedAt));
    kind(jdbc, id, "ITEM", item);
    kind(jdbc, id, "SHIP", ship);
    return id;
  }

  private static void kind(JdbcTemplate jdbc, UUID runId, String kind, String completeness) {
    jdbc.update(
        "INSERT INTO p4k_import_run_kind (run_id, kind, completeness) VALUES (?, ?, ?)",
        runId,
        kind,
        completeness);
  }

  private static UUID change(JdbcTemplate jdbc, UUID runId, String kind, String changeType) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO p4k_import_change (id, run_id, kind, guid, change_type) VALUES (?, ?, ?, ?,"
            + " ?)",
        id,
        runId,
        kind,
        UUID.randomUUID(),
        changeType);
    return id;
  }
}
