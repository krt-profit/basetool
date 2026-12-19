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
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;

/**
 * Verifies that V519 moves a ship type's game UUID to its P4K GUID only where a recorded P4K move
 * took the ship type from that game UUID and no other ship type holds the P4K GUID as its game UUID
 * (REQ-P4K-051). The script runs again inside a rolled-back transaction on the migrated schema.
 */
@SpringBootTest
class V519ShipTypeGameUuidMoveMigrationTest {

  private static final String SCRIPT =
      "db/migration/V519__move_ship_type_game_uuid_with_recorded_p4k_moves.sql";

  @Autowired private DataSource dataSource;

  @Test
  void movesTheGameUuidOfARecordedMoveOnly() throws Exception {
    try (Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      UUID run = run(connection);
      Fixture moved = Fixture.create();
      Fixture otherVehicle = Fixture.create();
      Fixture heldElsewhere = Fixture.create();
      Fixture unrecorded = Fixture.create();
      UUID wikiVehicle = UUID.randomUUID();
      ship(connection, moved.ship(), moved.base(), moved.edition());
      ship(connection, otherVehicle.ship(), otherVehicle.base(), wikiVehicle);
      ship(connection, heldElsewhere.ship(), heldElsewhere.base(), heldElsewhere.edition());
      ship(connection, UUID.randomUUID(), UUID.randomUUID(), heldElsewhere.base());
      ship(connection, unrecorded.ship(), unrecorded.base(), unrecorded.edition());
      for (Fixture recorded : new Fixture[] {moved, otherVehicle, heldElsewhere}) {
        move(connection, run, recorded.edition(), recorded.base());
      }

      try (var sql = connection.createStatement()) {
        sql.execute(
            new String(
                new ClassPathResource(SCRIPT).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8));
      }

      assertThat(gameUuid(connection, moved.ship())).isEqualTo(moved.base());
      assertThat(version(connection, moved.ship())).isEqualTo(1L);
      assertThat(gameUuid(connection, otherVehicle.ship())).isEqualTo(wikiVehicle);
      assertThat(gameUuid(connection, heldElsewhere.ship())).isEqualTo(heldElsewhere.edition());
      assertThat(gameUuid(connection, unrecorded.ship())).isEqualTo(unrecorded.edition());
      assertThat(version(connection, unrecorded.ship())).isZero();
      connection.rollback();
    }
  }

  /**
   * Records an applied run that reports the moves.
   *
   * @param connection the connection of the rolled-back transaction
   * @return the run id
   * @throws SQLException if the insert fails
   */
  private static @NotNull UUID run(@NotNull Connection connection) throws SQLException {
    UUID id = UUID.randomUUID();
    update(
        connection,
        "INSERT INTO p4k_import_run (id, channel, build_branch, build_version, change_number,"
            + " build_id, created_by, applied_at)"
            + " VALUES (?, 'LIVE', 'sc-alpha-4.10.0', '4.10.0', 519, 'build', ?, ?)",
        id,
        UUID.randomUUID(),
        Timestamp.from(Instant.parse("2026-12-19T06:13:00Z")));
    return id;
  }

  /**
   * Stores a ship type.
   *
   * @param connection the connection of the rolled-back transaction
   * @param id the ship type
   * @param p4kUuid its P4K GUID
   * @param gameUuid its game UUID
   * @throws SQLException if the insert fails
   */
  private static void ship(
      @NotNull Connection connection,
      @NotNull UUID id,
      @NotNull UUID p4kUuid,
      @NotNull UUID gameUuid)
      throws SQLException {
    update(
        connection,
        "INSERT INTO ship_type (id, version, name, p4k_uuid, external_uuid)"
            + " VALUES (?, 0, ?, ?, ?)",
        id,
        "V519 type " + id,
        p4kUuid,
        gameUuid);
  }

  /**
   * Reports a ship type's move from one P4K GUID to another under a run.
   *
   * @param connection the connection of the rolled-back transaction
   * @param run the run
   * @param from the GUID the ship type left
   * @param to the GUID it took
   * @throws SQLException if the insert fails
   */
  private static void move(
      @NotNull Connection connection, @NotNull UUID run, @NotNull UUID from, @NotNull UUID to)
      throws SQLException {
    update(
        connection,
        "INSERT INTO p4k_import_change (id, run_id, kind, guid, change_type, field_name,"
            + " old_value, new_value) VALUES (?, ?, 'SHIP', ?, 'CHANGED', 'p4k_uuid', ?, ?)",
        UUID.randomUUID(),
        run,
        to,
        from.toString(),
        to.toString());
  }

  /**
   * Reads a ship type's game UUID.
   *
   * @param connection the connection the script ran on
   * @param id the ship type
   * @return its game UUID
   * @throws SQLException if the query fails
   */
  private static @Nullable UUID gameUuid(@NotNull Connection connection, @NotNull UUID id)
      throws SQLException {
    return query(connection, "SELECT external_uuid FROM ship_type WHERE id = ?", id, UUID.class);
  }

  /**
   * Reads a ship type's optimistic-lock version.
   *
   * @param connection the connection the script ran on
   * @param id the ship type
   * @return its version
   * @throws SQLException if the query fails
   */
  private static @Nullable Long version(@NotNull Connection connection, @NotNull UUID id)
      throws SQLException {
    return query(connection, "SELECT version FROM ship_type WHERE id = ?", id, Long.class);
  }

  /**
   * Runs a query for one value of one row.
   *
   * @param connection the connection the script ran on
   * @param sql the query, with the row id as its only parameter
   * @param id the row id
   * @param type the value's type
   * @param <T> the value's type
   * @return the value
   * @throws SQLException if the query fails
   */
  private static <T> @Nullable T query(
      @NotNull Connection connection, @NotNull String sql, @NotNull UUID id, @NotNull Class<T> type)
      throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setObject(1, id);
      try (ResultSet rows = statement.executeQuery()) {
        rows.next();
        return rows.getObject(1, type);
      }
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
   * One ship type with the edition GUID it left and the base GUID it holds.
   *
   * @param ship the ship type
   * @param edition the GUID it left
   * @param base the GUID it holds
   */
  private record Fixture(@NotNull UUID ship, @NotNull UUID edition, @NotNull UUID base) {

    /**
     * Creates a fixture of fresh ids.
     *
     * @return the fixture
     */
    static @NotNull Fixture create() {
      return new Fixture(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    }
  }
}
