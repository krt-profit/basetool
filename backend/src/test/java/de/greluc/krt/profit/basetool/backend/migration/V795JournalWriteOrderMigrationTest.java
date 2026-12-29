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
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * An upgrade numbers the stored journal entries by transaction, time and id, the order an undo
 * walked them in, and goes on counting behind them (REQ-LXCH-008).
 */
@Testcontainers
class V795JournalWriteOrderMigrationTest {

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
          DockerImageName.parse(TestImages.POSTGRES).asCompatibleSubstituteFor("postgres"));

  private static final String EARLY = "2026-01-01T00:00:00Z";
  private static final String LATE = "2026-01-02T00:00:00Z";

  @Test
  void storedEntriesAreNumberedAsTheUndoWalkedThem_andTheNextOneFollows() {
    DriverManagerDataSource dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(dataSource).target("794").load().migrate();
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    UUID member = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO app_user (id, username, version) VALUES (?, ?, 0)", member, "v795-" + member);
    entry(jdbc, member, "later transaction", 9, EARLY, 1);
    entry(jdbc, member, "later time", 7, LATE, 2);
    entry(jdbc, member, "higher id", 7, EARLY, 4);
    entry(jdbc, member, "first", 7, EARLY, 3);

    Flyway.configure().dataSource(dataSource).target("795").load().migrate();
    entry(jdbc, member, "written since", 1, EARLY, 5);

    assertThat(
            jdbc.queryForList("SELECT entity_key FROM exchange_journal ORDER BY seq", String.class))
        .containsExactly("first", "higher id", "later time", "later transaction", "written since");
    assertThat(
            jdbc.queryForObject("SELECT count(DISTINCT seq) FROM exchange_journal", Integer.class))
        .isEqualTo(5);
  }

  private static void entry(
      @NotNull JdbcTemplate jdbc,
      @NotNull UUID member,
      @NotNull String key,
      long tx,
      @NotNull String at,
      long id) {
    jdbc.update(
        """
        INSERT INTO exchange_journal (id, user_id, client_id, installation_key, batch_id, resource,
          entity_key, action, removal, tx, recorded_at)
        VALUES (?, ?, 'versekit', 'key', ?, 'BLUEPRINT', ?, 'BLUEPRINT_ADD', FALSE, ?,
          CAST(? AS TIMESTAMPTZ))
        """,
        new UUID(0L, id),
        member,
        UUID.randomUUID(),
        key,
        tx,
        at);
  }
}
