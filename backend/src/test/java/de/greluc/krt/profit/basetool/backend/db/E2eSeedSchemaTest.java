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

package de.greluc.krt.profit.basetool.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.InitScriptPostgres;
import de.greluc.krt.profit.basetool.testsupport.e2e.E2eSeedStatement;
import de.greluc.krt.profit.basetool.testsupport.e2e.E2eStackSeed;
import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Every SQL seed of the E2E stack applies to the migrated schema the way the stack runs it
 * (REQ-OPS-067).
 *
 * <p>The database is set up as the stack's {@code db-backend-dev}: the shipped init scripts create
 * the owner and the DML-only runtime role, and the one-shot migration step migrates as the owner.
 * The stack base is then seeded as the stack's seeder does, as the database superuser: a row in
 * {@code app_user} for every account of {@link E2eStackSeed#ACCOUNT_ROLES}, standing in for the row
 * the backend writes at the account's first sign-in, then the scripts of {@link
 * E2eStackSeed#SQL_SEEDS} in order. What the running backend writes on its own (the baseline roles
 * of its startup, so the stored roles too) and what the stack seeds through the REST API are not
 * rebuilt; a script that reads such a row fails here, naming its statement.
 *
 * <p>Each script then runs on a copy of that base, after what {@link E2eSeedFiles#appliedBefore}
 * names, and once more, as a second test class applies it on the same stack. The JDBC statements
 * the stack's seeder runs beside the scripts, {@link E2eSeedStatement}, run once each on a copy of
 * that base ({@link E2eSeedStatementRunner}).
 */
@Testcontainers
@Timeout(300)
class E2eSeedSchemaTest {

  private static final String OWNER_ROLE = "basetool_backend_e2e";

  private static final InitScriptPostgres.Login OWNER =
      new InitScriptPostgres.Login(OWNER_ROLE, "e2e-seed-owner-thr0waway-pw");

  private static final InitScriptPostgres.Login APP =
      new InitScriptPostgres.Login("basetool_backend_app_e2e", "e2e-seed-app-thr0waway-pw");

  /** The database of the stack base, named as the E2E stack's backend database is. */
  private static final String STACK_BASE = "krt_basetool_e2e";

  /** The copy of the stack base a test seeds; the class runs one test at a time. */
  private static final String COPY = "e2e_seed_copy";

  private static final String CREATE_COPY =
      "CREATE DATABASE " + COPY + " TEMPLATE " + STACK_BASE + " OWNER " + OWNER_ROLE;

  private static final String DROP_COPY = "DROP DATABASE " + COPY + " WITH (FORCE)";

  private static final String MAINTENANCE_DATABASE = "postgres";

  private static final String ACCOUNT =
      "INSERT INTO app_user (id, version, created_at, updated_at, username)"
          + " VALUES (gen_random_uuid(), 0, now(), now(), ?)";

  /** A game item the stack base does not hold. */
  private static final UUID PLANTED_GAME_ITEM =
      UUID.fromString("0e2e0000-0000-4000-8000-00000000f003");

  @Container
  private static final PostgreSQLContainer POSTGRES =
      InitScriptPostgres.withRuntimeRole(OWNER, APP).withDatabaseName(STACK_BASE);

  @BeforeAll
  static void migrateAsTheOwnerAndSeedTheStackBase() throws Exception {
    assertThat(InitScriptPostgres.migrateAsOwner(POSTGRES, OWNER)).isZero();
    assertThat(E2eSeedFiles.names())
        .as("the scripts of E2eStackSeed.SQL_SEEDS in %s", E2eSeedFiles.DIRECTORY)
        .containsAll(E2eStackSeed.SQL_SEEDS);
    try (Connection superuser = superuser(STACK_BASE)) {
      signInTheStackAccounts(superuser);
      for (String script : E2eStackSeed.SQL_SEEDS) {
        E2eSeedRunner.applyFirst(superuser, script, E2eSeedFiles.read(script));
      }
    }
  }

  static Stream<String> seedScripts() throws IOException {
    return E2eSeedFiles.names().stream();
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("seedScripts")
  @DisplayName("an E2E seed applies to the migrated schema on the stack base, and again")
  void appliesToTheMigratedSchemaOnTheStackBaseAndAgain(String name) throws Exception {
    String script = E2eSeedFiles.read(name);
    try (DatabaseCopy copy = copyOfTheStackBase();
        Connection superuser = copy.connect()) {
      if (!E2eStackSeed.SQL_SEEDS.contains(name)) {
        for (String earlier : E2eSeedFiles.appliedBefore(name, E2eSeedFiles.names())) {
          E2eSeedRunner.applyFirst(superuser, earlier, E2eSeedFiles.read(earlier));
        }
        E2eSeedRunner.applyFirst(superuser, name, script);
      }
      E2eSeedRunner.applyAgain(superuser, name, script);
    }
  }

  @Test
  @DisplayName("every JDBC statement of the E2E seeder runs on the stack base")
  void everyJdbcStatementOfTheSeederRunsOnTheStackBase() throws SQLException {
    try (DatabaseCopy copy = copyOfTheStackBase();
        Connection superuser = copy.connect()) {
      E2eSeedStatementRunner.runAll(superuser);
    }
  }

  @Test
  @DisplayName("proof: a seeder statement with a misspelled column fails, naming it")
  void aSeederStatementWithAMisspelledColumnFailsNamingIt() throws SQLException {
    try (DatabaseCopy copy = copyOfTheStackBase();
        Connection superuser = copy.connect()) {
      assertThatThrownBy(() ->
              E2eSeedStatementRunner.run(
                  superuser,
                  "PLANTED_STATEMENT",
                  "UPDATE game_item SET item_clas = ? WHERE id = ?",
                  List.of("MILITARY", PLANTED_GAME_ITEM),
                  0))
          .isInstanceOf(AssertionError.class)
          .hasMessageContaining("PLANTED_STATEMENT fails on the migrated schema")
          .hasMessageContaining("\"item_clas\"");
    }
  }

  @Test
  @DisplayName("proof: a seeder write that misses its row fails, naming it")
  void aSeederWriteThatMissesItsRowFailsNamingIt() throws SQLException {
    try (DatabaseCopy copy = copyOfTheStackBase();
        Connection superuser = copy.connect()) {
      assertThatThrownBy(() ->
              E2eSeedStatementRunner.run(
                  superuser,
                  "PLANTED_STATEMENT",
                  "UPDATE game_item SET item_class = ? WHERE id = ?",
                  List.of("MILITARY", PLANTED_GAME_ITEM),
                  1))
          .isInstanceOf(AssertionError.class)
          .hasMessageContaining("PLANTED_STATEMENT changed 0 rows on the stack base, not 1");
    }
  }

  @Test
  @DisplayName("proof: a misspelled column fails, naming the script and the statement")
  void aMisspelledColumnFailsNamingTheScriptAndTheStatement() throws SQLException {
    String planted =
        """
        INSERT INTO manufacturer (id, version, created_at, updated_at, name, abbreviation, hidden)
        VALUES ('0e2e0000-0000-4000-8000-00000000f001', 0, now(), now(), 'Planted Maker', 'PLM',
                false);
        UPDATE manufacturer SET abbrevation = 'PLX'
        WHERE id = '0e2e0000-0000-4000-8000-00000000f001';
        """;
    try (DatabaseCopy copy = copyOfTheStackBase();
        Connection superuser = copy.connect()) {
      assertThatThrownBy(() -> E2eSeedRunner.applyFirst(superuser, "planted-seed.sql", planted))
          .isInstanceOf(AssertionError.class)
          .hasMessageContaining("planted-seed.sql, statement 2 of 2, fails on the migrated schema")
          .hasMessageContaining("\"abbrevation\"");
    }
  }

  @Test
  @DisplayName("proof: a write that changes no row on a fresh stack is reported, and not again")
  void aWriteThatChangesNoRowIsReportedOnTheFirstRunOnly() throws SQLException {
    String planted = "UPDATE manufacturer SET hidden = true WHERE name = 'No Such Maker';";
    try (DatabaseCopy copy = copyOfTheStackBase();
        Connection superuser = copy.connect()) {
      assertThatThrownBy(() -> E2eSeedRunner.applyFirst(superuser, "planted-seed.sql", planted))
          .isInstanceOf(AssertionError.class)
          .hasMessageContaining("planted-seed.sql, statement 1 of 1, changed no row");
      assertThatCode(() -> E2eSeedRunner.applyAgain(superuser, "planted-seed.sql", planted))
          .doesNotThrowAnyException();
    }
  }

  @Test
  @DisplayName("proof: a seed that cannot run twice fails its second run")
  void aSeedThatCannotRunTwiceFailsItsSecondRun() throws SQLException {
    String planted =
        """
        INSERT INTO manufacturer (id, version, created_at, updated_at, name, abbreviation, hidden)
        VALUES ('0e2e0000-0000-4000-8000-00000000f002', 0, now(), now(), 'Planted Twice', 'PLT',
                false);
        """;
    try (DatabaseCopy copy = copyOfTheStackBase();
        Connection superuser = copy.connect()) {
      E2eSeedRunner.applyFirst(superuser, "planted-seed.sql", planted);
      assertThatThrownBy(() -> E2eSeedRunner.applyAgain(superuser, "planted-seed.sql", planted))
          .isInstanceOf(AssertionError.class)
          .hasMessageContaining("planted-seed.sql, statement 1 of 1, fails on the migrated schema");
    }
  }

  /**
   * Gives every account the stack signs in the {@code app_user} row its first sign-in leaves.
   *
   * @param superuser an autocommit connection of the database superuser
   * @throws SQLException when a statement fails
   */
  private static void signInTheStackAccounts(Connection superuser) throws SQLException {
    try (PreparedStatement account = superuser.prepareStatement(ACCOUNT)) {
      for (String username : E2eStackSeed.ACCOUNT_ROLES.keySet()) {
        account.setString(1, username);
        account.executeUpdate();
      }
    }
  }

  private static Connection superuser(String database) throws SQLException {
    return DriverManager.getConnection(
        POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + database),
        POSTGRES.getUsername(),
        POSTGRES.getPassword());
  }

  private static DatabaseCopy copyOfTheStackBase() throws SQLException {
    onTheMaintenanceDatabase(CREATE_COPY);
    return new DatabaseCopy();
  }

  private static void onTheMaintenanceDatabase(String statement) throws SQLException {
    try (Connection maintenance = superuser(MAINTENANCE_DATABASE);
        Statement sql = maintenance.createStatement()) {
      sql.execute(statement);
    }
  }

  /**
   * The database {@link #COPY}, copied from the stack base and owned by the owner role as the
   * stack's database is, and dropped on close.
   */
  private static final class DatabaseCopy implements AutoCloseable {

    /**
     * Opens an autocommit connection of the database superuser to the copy.
     *
     * @return the connection
     * @throws SQLException when the connection fails
     */
    Connection connect() throws SQLException {
      return superuser(COPY);
    }

    @Override
    public void close() throws SQLException {
      onTheMaintenanceDatabase(DROP_COPY);
    }
  }
}
