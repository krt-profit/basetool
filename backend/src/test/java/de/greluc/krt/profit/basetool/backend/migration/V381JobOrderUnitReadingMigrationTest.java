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

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/** Checks that V381 retains only concrete organisational facts verifiable in the migrated data. */
@SpringBootTest
class V381JobOrderUnitReadingMigrationTest {

  @Autowired private DataSource dataSource;

  @Test
  void currentPartiesAndActiveOrEndedClaimsRetainReadWithoutInventedEarlierUnits()
      throws Exception {
    UUID order = UUID.randomUUID();
    UUID responsible = UUID.randomUUID();
    UUID requester = UUID.randomUUID();
    UUID activeClaim = UUID.randomUUID();
    UUID endedClaim = UUID.randomUUID();
    UUID unrelated = UUID.randomUUID();
    try (Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      try (Statement sql = connection.createStatement()) {
        sql.execute("CREATE SCHEMA v381_fixture");
        sql.execute("SET LOCAL search_path TO v381_fixture");
        sql.execute("CREATE TABLE org_unit (id UUID PRIMARY KEY)");
        sql.execute(
            "CREATE TABLE job_order (id UUID PRIMARY KEY, responsible_org_unit_id UUID,"
                + " requesting_org_unit_id UUID)");
        sql.execute(
            "CREATE TABLE material_claim (job_order_id UUID, claiming_org_unit_id UUID,"
                + " ended_at TIMESTAMP WITH TIME ZONE)");
      }
      insert(
          connection,
          "INSERT INTO org_unit VALUES (?), (?), (?), (?), (?)",
          responsible,
          requester,
          activeClaim,
          endedClaim,
          unrelated);
      insert(connection, "INSERT INTO job_order VALUES (?, ?, ?)", order, responsible, requester);
      insert(
          connection,
          "INSERT INTO material_claim VALUES (?, ?, NULL), (?, ?, CURRENT_TIMESTAMP), (?, ?, NULL)",
          order,
          activeClaim,
          order,
          endedClaim,
          order,
          responsible);

      ScriptUtils.executeSqlScript(
          connection,
          new ClassPathResource("db/migration/V381__retain_observed_job_order_unit_reading.sql"));

      try (Statement sql = connection.createStatement();
          var rows = sql.executeQuery("SELECT org_unit_id FROM job_order_unit_read_history")) {
        Set<UUID> observed = new LinkedHashSet<>();
        while (rows.next()) {
          observed.add(rows.getObject(1, UUID.class));
        }
        assertThat(observed)
            .containsExactlyInAnyOrder(responsible, requester, activeClaim, endedClaim)
            .doesNotContain(unrelated);
      }
      try (Statement sql = connection.createStatement();
          var rows = sql.executeQuery("SELECT count(*) FROM job_order_unit_read_history")) {
        rows.next();
        assertThat(rows.getInt(1)).isEqualTo(4);
      }
      connection.rollback();
    }
  }

  /**
   * Runs one fixed insert of the fixture, its values bound in order.
   *
   * @param connection the fixture's connection
   * @param sql the insert
   * @param values the values of its parameters
   * @throws SQLException when the insert fails
   */
  private static void insert(Connection connection, String sql, UUID... values)
      throws SQLException {
    try (PreparedStatement insert = connection.prepareStatement(sql)) {
      for (int i = 0; i < values.length; i++) {
        insert.setObject(i + 1, values[i]);
      }
      insert.executeUpdate();
    }
  }
}
