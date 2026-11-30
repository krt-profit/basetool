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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verifies that V455 rewrites every instant the Jackson 2 mapper stored as decimal epoch seconds
 * into the ISO-8601 string {@link Instant#toString()} prints, and leaves everything else as it was
 * (REQ-DATA-049).
 */
@SpringBootTest
class V455JsonColumnInstantsMigrationTest {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private static final String MIGRATION =
      "db/migration/V455__json_column_instants_as_iso_strings.sql";

  private static final Instant WHOLE_SECOND = Instant.ofEpochSecond(1_796_033_730L);

  private static final Instant MILLIS = Instant.ofEpochSecond(1_796_033_730L, 120_000_000L);

  private static final Instant MICROS = Instant.ofEpochSecond(1_796_033_730L, 123_456_000L);

  private static final Instant NANOS = Instant.ofEpochSecond(1_794_560_847L, 977_685_906L);

  @Autowired private DataSource dataSource;

  @Test
  void rewritesTheTopLevelAndListedInstantsOfAGameItemsWikiMetadata() throws Exception {
    try (Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      createShadowTables(connection);
      insert(
          connection,
          "game_item",
          "wiki_metadata",
          1,
          """
          {"source":"SC_WIKI","sourceUpdatedAt":1796033730.000000000,
           "uexPriceEvidence":[{"priceBuy":1200.5,"updatedAt":1794560847.977685906},
             {"updatedAt":null},{"updatedAt":"2026-01-01T00:00:00Z"},{"priceSell":3}]}
          """);
      insert(connection, "game_item", "wiki_metadata", 2, null);
      insert(
          connection,
          "game_item",
          "wiki_metadata",
          3,
          """
          {"sourceUpdatedAt":"2026-11-30T10:15:30Z","uexPriceEvidence":[]}
          """);

      migrate(connection);

      Map<Integer, JsonNode> rows = read(connection, "game_item", "wiki_metadata");
      assertThat(rows.get(1))
          .isEqualTo(
              JSON.readTree(
                  """
                  {"source":"SC_WIKI","sourceUpdatedAt":"%s",
                   "uexPriceEvidence":[{"priceBuy":1200.5,"updatedAt":"%s"},
                     {"updatedAt":null},{"updatedAt":"2026-01-01T00:00:00Z"},{"priceSell":3}]}
                  """
                      .formatted(WHOLE_SECOND, NANOS)));
      assertThat(rows.get(2)).isNull();
      assertThat(rows.get(3))
          .isEqualTo(
              JSON.readTree(
                  "{\"sourceUpdatedAt\":\"2026-11-30T10:15:30Z\",\"uexPriceEvidence\":[]}"));
      assertNoHelperFunctionLeft(connection);
      connection.rollback();
    }
  }

  @Test
  void rewritesTheRecordedInstantOfEveryClaimChangeAndProvisionFactInOrder() throws Exception {
    try (Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      createShadowTables(connection);
      insert(
          connection,
          "material_claim",
          "changes",
          1,
          """
          [{"reason":"PROMISE_CHANGED","amount":14.0,"recordedAt":1794560847.977685906},
           {"reason":"PROVISION_CREDITED","amount":12.0,"recordedAt":1796033730.123456000}]
          """);
      insert(connection, "material_claim", "changes", 2, "[]");
      insert(
          connection,
          "material_provision_credit",
          "fact_history",
          1,
          """
          [{"reason":"PROVISION_RECORDED","previous":null,"current":{"quantityAmount":3.0},
            "recordedAt":1796033730.120000000}]
          """);

      migrate(connection);

      Map<Integer, JsonNode> claims = read(connection, "material_claim", "changes");
      assertThat(claims.get(1))
          .isEqualTo(
              JSON.readTree(
                  """
                  [{"reason":"PROMISE_CHANGED","amount":14.0,"recordedAt":"%s"},
                   {"reason":"PROVISION_CREDITED","amount":12.0,"recordedAt":"%s"}]
                  """
                      .formatted(NANOS, MICROS)));
      assertThat(claims.get(2)).isEqualTo(JSON.readTree("[]"));
      assertThat(read(connection, "material_provision_credit", "fact_history").get(1))
          .isEqualTo(
              JSON.readTree(
                  """
                  [{"reason":"PROVISION_RECORDED","previous":null,"current":{"quantityAmount":3.0},
                    "recordedAt":"%s"}]
                  """
                      .formatted(MILLIS)));
      connection.rollback();
    }
  }

  @Test
  void aSecondRunChangesNothing() throws Exception {
    try (Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      createShadowTables(connection);
      insert(
          connection,
          "material_claim",
          "changes",
          1,
          "[{\"reason\":\"PROMISE_CHANGED\",\"recordedAt\":1794560847.977685906}]");
      migrate(connection);
      Map<Integer, JsonNode> once = read(connection, "material_claim", "changes");

      migrate(connection);

      assertThat(read(connection, "material_claim", "changes")).isEqualTo(once);
      connection.rollback();
    }
  }

  private static void createShadowTables(@NotNull Connection connection) throws SQLException {
    execute(connection, "CREATE TEMP TABLE game_item (id INT PRIMARY KEY, wiki_metadata JSONB)");
    execute(
        connection,
        "CREATE TEMP TABLE material_claim (id INT PRIMARY KEY, changes JSONB NOT NULL)");
    execute(
        connection,
        "CREATE TEMP TABLE material_provision_credit (id INT PRIMARY KEY,"
            + " fact_history JSONB NOT NULL CHECK (jsonb_typeof(fact_history) = 'array'))");
  }

  private static void insert(
      @NotNull Connection connection,
      @NotNull String table,
      @NotNull String column,
      int id,
      @Nullable String json)
      throws SQLException {
    try (PreparedStatement insert =
        connection.prepareStatement(
            "INSERT INTO " + table + " (id, " + column + ") VALUES (?, CAST(? AS jsonb))")) {
      insert.setInt(1, id);
      insert.setString(2, json);
      assertThat(insert.executeUpdate()).isEqualTo(1);
    }
  }

  private static void migrate(@NotNull Connection connection) {
    ScriptUtils.executeSqlScript(connection, new ClassPathResource(MIGRATION));
  }

  @NotNull
  private static Map<Integer, JsonNode> read(
      @NotNull Connection connection, @NotNull String table, @NotNull String column)
      throws SQLException {
    Map<Integer, JsonNode> rows = new LinkedHashMap<>();
    try (var sql = connection.createStatement();
        ResultSet result =
            sql.executeQuery("SELECT id, " + column + "::text FROM " + table + " ORDER BY id")) {
      while (result.next()) {
        String json = result.getString(2);
        rows.put(result.getInt(1), json == null ? null : JSON.readTree(json));
      }
    }
    return rows;
  }

  private static void assertNoHelperFunctionLeft(@NotNull Connection connection)
      throws SQLException {
    try (var sql = connection.createStatement();
        ResultSet result =
            sql.executeQuery(
                "SELECT count(*) FROM pg_proc WHERE proname IN"
                    + " ('iso_instant_from_epoch_seconds', 'iso_instants_at_key')")) {
      assertThat(result.next()).isTrue();
      assertThat(result.getLong(1)).isZero();
    }
  }

  private static void execute(@NotNull Connection connection, @NotNull String statement)
      throws SQLException {
    try (var sql = connection.createStatement()) {
      sql.execute(statement);
    }
  }
}
