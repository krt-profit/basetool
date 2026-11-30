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

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;

/**
 * Verifies that V462 writes every ship into the exchange ship feed once, so a client holding a
 * cursor learns each ship's {@code typeStatus} without a new snapshot (REQ-XCH-017). The script
 * runs again inside a rolled-back transaction on the migrated schema.
 */
@SpringBootTest
class V462ShipTypeStatusMigrationTest {

  private static final String SCRIPT =
      "db/migration/V462__exchange_ship_feed_follows_ship_type_status.sql";

  @Autowired private DataSource dataSource;

  @Test
  void writesEveryShipIntoTheShipFeedOnce() throws Exception {
    try (Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      UUID owner = UUID.randomUUID();
      UUID shipType = UUID.randomUUID();
      UUID first = UUID.randomUUID();
      UUID second = UUID.randomUUID();
      update(
          connection,
          "INSERT INTO app_user (id, username, version) VALUES (?, ?, 0)",
          owner,
          "v462-owner-" + owner);
      update(
          connection,
          "INSERT INTO ship_type (id, name) VALUES (?, ?)",
          shipType,
          "V462 type " + shipType);
      for (UUID ship : List.of(first, second)) {
        update(
            connection,
            "INSERT INTO ship (id, version, ship_type_id, insurance, fitted, owner_id)"
                + " VALUES (?, 0, ?, 'LTI', FALSE, ?)",
            ship,
            shipType,
            owner);
      }
      update(
          connection,
          "DELETE FROM exchange_change WHERE tx = (pg_current_xact_id()::text)::bigint");

      try (var sql = connection.createStatement()) {
        sql.execute(
            new String(
                new ClassPathResource(SCRIPT).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8));
      }

      assertThat(announced(connection, owner))
          .containsExactlyInAnyOrder(first.toString(), second.toString());
      assertThat(
              count(
                  connection,
                  "SELECT COUNT(*) FROM (SELECT 1 FROM exchange_change WHERE resource = 'SHIP'"
                      + " AND tx = (pg_current_xact_id()::text)::bigint"
                      + " GROUP BY user_id, entity_key HAVING COUNT(*) > 1) twice"))
          .as("no ship is written into the feed twice")
          .isZero();
      connection.rollback();
    }
  }

  /**
   * Runs one statement with its parameters.
   *
   * @param connection the connection of the rolled-back transaction
   * @param sql the statement
   * @param parameters its parameters, in order
   * @throws SQLException if it fails
   */
  private static void update(
      @NotNull Connection connection, @NotNull String sql, @NotNull Object... parameters)
      throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      for (int i = 0; i < parameters.length; i++) {
        statement.setObject(i + 1, parameters[i]);
      }
      statement.executeUpdate();
    }
  }

  /**
   * Lists the ship keys this transaction announced to a member.
   *
   * @param connection the connection the script ran on
   * @param member the member whose feed is read
   * @return the keys, once per entry
   * @throws SQLException if the query fails
   */
  private static @NotNull List<String> announced(
      @NotNull Connection connection, @NotNull UUID member) throws SQLException {
    List<String> keys = new ArrayList<>();
    try (PreparedStatement statement =
        connection.prepareStatement(
            "SELECT entity_key FROM exchange_change WHERE user_id = ? AND resource = 'SHIP'"
                + " AND tx = (pg_current_xact_id()::text)::bigint")) {
      statement.setObject(1, member);
      try (ResultSet rows = statement.executeQuery()) {
        while (rows.next()) {
          keys.add(rows.getString(1));
        }
      }
    }
    return keys;
  }

  /**
   * Runs a query that answers one number.
   *
   * @param connection the connection the script ran on
   * @param sql the query
   * @return the number it answers
   * @throws SQLException if the query fails
   */
  private static long count(@NotNull Connection connection, @NotNull String sql)
      throws SQLException {
    try (var statement = connection.createStatement();
        ResultSet rows = statement.executeQuery(sql)) {
      rows.next();
      return rows.getLong(1);
    }
  }
}
