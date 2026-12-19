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
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;

/**
 * Verifies that V520 restores a ship type the RSI-slug twin rule merged away while the survivor's
 * own UEX listing carried the same store slug, and leaves every other merge in place (REQ-P4K-053,
 * REQ-DATA-042). The script runs again inside a rolled-back transaction on the migrated schema.
 */
@SpringBootTest
class V520RestoreSharedStoreSlugMergesMigrationTest {

  private static final String SCRIPT =
      "db/migration/V520__restore_ship_types_merged_by_a_shared_store_slug.sql";

  private static final String STORE =
      "https://robertsspaceindustries.com/pledge/ships/starlancer/Starlancer-TAC";

  private static final String RSI_SLUG = "RSI_SLUG_OF_IDENTITY";

  @Autowired private DataSource dataSource;

  @Test
  void restoresOnlyAnUnreferencedRsiSlugMergeIntoTheListingOfTheSameStoreSlug() throws Exception {
    try (Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      UUID survivor = ship(connection, "V520 Starlancer TAC", STORE + "/");
      UUID restored = merge(connection, survivor, "V520 Starlancer BLD", STORE, RSI_SLUG, 0);
      UUID otherReason =
          merge(
              connection,
              survivor,
              "V520 Starlancer TAC Twin",
              STORE,
              "NAME_WITHOUT_MANUFACTURER_IS_P4K_NAME",
              0);
      UUID referenced =
          merge(connection, survivor, "V520 Starlancer Referenced", STORE, RSI_SLUG, 2);
      UUID unshared =
          merge(
              connection,
              survivor,
              "V520 Starlancer Unshared",
              STORE.replace("Starlancer-TAC", "Starlancer-MAX"),
              RSI_SLUG,
              0);
      UUID nameTaken = merge(connection, survivor, "V520 Starlancer Taken", STORE, RSI_SLUG, 0);
      ship(connection, "v520 starlancer taken", STORE);

      try (var sql = connection.createStatement()) {
        sql.execute(
            new String(
                new ClassPathResource(SCRIPT).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8));
      }

      assertThat(count(connection, "SELECT count(*) FROM ship_type WHERE id = ?", restored))
          .isOne();
      assertThat(
              count(
                  connection,
                  "SELECT count(*) FROM ship_type WHERE id = ? AND name = 'V520 Starlancer BLD'"
                      + " AND url_store = '"
                      + STORE
                      + "' AND uex_vehicle_id IS NOT NULL",
                  restored))
          .isOne();
      assertThat(redirects(connection, restored)).isZero();
      for (UUID kept : new UUID[] {otherReason, referenced, unshared, nameTaken}) {
        assertThat(count(connection, "SELECT count(*) FROM ship_type WHERE id = ?", kept)).isZero();
        assertThat(redirects(connection, kept)).isOne();
      }
      connection.rollback();
    }
  }

  /**
   * Stores a ship type with a UEX listing of its own.
   *
   * @param connection the connection of the rolled-back transaction
   * @param name its name
   * @param urlStore its UEX store URL
   * @return its id
   * @throws SQLException if the insert fails
   */
  private static @NotNull UUID ship(
      @NotNull Connection connection, @NotNull String name, @NotNull String urlStore)
      throws SQLException {
    UUID id = UUID.randomUUID();
    update(
        connection,
        "INSERT INTO ship_type (id, version, name, uex_vehicle_id, url_store)"
            + " VALUES (?, 0, ?, ?, ?)",
        id,
        name,
        ThreadLocalRandom.current().nextInt(1_000_000, Integer.MAX_VALUE),
        urlStore);
    return id;
  }

  /**
   * Merges a new UEX listing into a ship type as the ship-type merge does: snapshot, redirect,
   * delete and audit event.
   *
   * @param connection the connection of the rolled-back transaction
   * @param survivor the ship type that stays
   * @param name the merged listing's name
   * @param urlStore the merged listing's store URL
   * @param reason the merge reason
   * @param references the references the merge moved
   * @return the merged ship type's id
   * @throws SQLException if a statement fails
   */
  private static @NotNull UUID merge(
      @NotNull Connection connection,
      @NotNull UUID survivor,
      @NotNull String name,
      @NotNull String urlStore,
      @NotNull String reason,
      int references)
      throws SQLException {
    UUID retired = ship(connection, name, urlStore);
    update(
        connection,
        "INSERT INTO ship_type_redirect (id, canonical_id, retired_snapshot, uex_vehicle_id)"
            + " SELECT old_type.id, new_type.id,"
            + " jsonb_build_object('retiredShipType', to_jsonb(old_type),"
            + " 'survivingShipType', to_jsonb(new_type)), old_type.uex_vehicle_id"
            + " FROM ship_type old_type JOIN ship_type new_type ON new_type.id = ?"
            + " WHERE old_type.id = ?",
        survivor,
        retired);
    update(connection, "DELETE FROM ship_type WHERE id = ?", retired);
    update(
        connection,
        "INSERT INTO audit_event (id, occurred_at, domain, event_type, actor_handle, subject_id,"
            + " details) VALUES (?, now(), 'CATALOGUE', 'CATALOGUE_SHIP_TYPE_MERGED', 'system', ?,"
            + " ?)",
        UUID.randomUUID(),
        survivor,
        "retiredShipType=" + retired + " reason=" + reason + " references=" + references);
    return retired;
  }

  /**
   * Counts the redirects of a merged ship type.
   *
   * @param connection the connection the script ran on
   * @param retired the merged ship type
   * @return the number of redirects
   * @throws SQLException if the query fails
   */
  private static long redirects(@NotNull Connection connection, @NotNull UUID retired)
      throws SQLException {
    return count(connection, "SELECT count(*) FROM ship_type_redirect WHERE id = ?", retired);
  }

  /**
   * Runs a count query.
   *
   * @param connection the connection the script ran on
   * @param sql the query, with a row id as its only parameter
   * @param id the row id
   * @return the count
   * @throws SQLException if the query fails
   */
  private static long count(@NotNull Connection connection, @NotNull String sql, @NotNull UUID id)
      throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setObject(1, id);
      try (ResultSet rows = statement.executeQuery()) {
        rows.next();
        return rows.getLong(1);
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
}
