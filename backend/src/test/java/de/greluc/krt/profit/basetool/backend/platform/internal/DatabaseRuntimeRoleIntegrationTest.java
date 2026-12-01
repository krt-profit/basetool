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

import de.greluc.krt.profit.basetool.backend.platform.api.DatabaseMigrationCommand;
import de.greluc.krt.profit.basetool.backend.platform.api.DatabaseMigrations;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * The runtime role and the one-shot migration step of REQ-DATA-051 against the production
 * PostgreSQL image.
 *
 * <p>A cluster initialised by the shipped init scripts is migrated by {@link
 * DatabaseMigrationCommand} as the owner role; the runtime role then validates the schema, works on
 * its rows and may change none of it. A database set up before the runtime role existed is given it
 * by the shipped {@code scripts/db-runtime-role.sql}.
 */
@Testcontainers
@Timeout(300)
class DatabaseRuntimeRoleIntegrationTest {

  private static final Path INIT_SCRIPTS = Path.of("../docker/postgres/initdb");
  private static final List<String> INIT_SCRIPT_NAMES =
      List.of("10-service-owner.sql", "20-backend-extensions.sql", "30-backend-runtime-role.sql");
  private static final Path RUNTIME_ROLE_SCRIPT = Path.of("../scripts/db-runtime-role.sql");
  private static final String RUNTIME_ROLE_SCRIPT_IN_CONTAINER = "/tmp/db-runtime-role.sql";
  private static final String OWNER = "basetool_backend";
  private static final String OWNER_PASSWORD = "owner-thr0waway-pw";
  private static final String APP = "basetool_backend_app";
  private static final String APP_PASSWORD = "app'thr0w\"away$%s\\;--";
  private static final String LEGACY_DATABASE = "legacy_runtime";
  private static final String LEGACY_OWNER = "legacy_owner";
  private static final String LEGACY_OWNER_PASSWORD = "legacy-owner-thr0waway-pw";
  private static final String LEGACY_APP = "legacy_app";
  private static final String LEGACY_APP_PASSWORD = "legacy-app-thr0waway-pw";
  private static final String INSUFFICIENT_PRIVILEGE = "42501";
  private static final String ROLE_ATTRIBUTES =
      "SELECT concat_ws(',', rolsuper, rolcreatedb, rolcreaterole, rolreplication, rolbypassrls,"
          + " rolcanlogin) FROM pg_roles WHERE rolname = current_user";
  private static final String OWNED_BY_SESSION =
      "SELECT (SELECT count(*) FROM pg_class WHERE relowner = current_user::regrole)"
          + " + (SELECT count(*) FROM pg_proc WHERE proowner = current_user::regrole)"
          + " + (SELECT count(*) FROM pg_namespace WHERE nspowner = current_user::regrole)";
  private static final String TABLES =
      "SELECT count(*) FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind = 'r'";
  private static final String INSTALLED_BY =
      "SELECT string_agg(DISTINCT installed_by, ',') FROM flyway_schema_history";

  @Container private static final PostgreSQLContainer POSTGRES = postgres();

  @BeforeAll
  static void migrateAsTheOwnerRole() {
    assertThat(DatabaseMigrationCommand.run(dataSourceArguments(POSTGRES.getJdbcUrl()))).isZero();
  }

  @Test
  void theRuntimeRoleValidatesTheMigratedSchemaAndWorksOnItsRowsOnly() throws Exception {
    String url = POSTGRES.getJdbcUrl();

    DatabaseMigrationMode.VALIDATE.apply(flyway(url, APP, APP_PASSWORD));

    try (Connection app = DriverManager.getConnection(url, APP, APP_PASSWORD)) {
      assertThat(single(app, ROLE_ATTRIBUTES)).isEqualTo("f,f,f,f,f,t");
      assertThat(single(app, OWNED_BY_SESSION)).isEqualTo("0");
      assertThat(single(app, INSTALLED_BY))
          .as("the step ran every migration as the owner role")
          .isEqualTo(OWNER);
      assertDataManipulationWorks(app);
      assertRefused(
          app,
          "CREATE TABLE intruder (id int)",
          "DROP TABLE erased_account",
          "ALTER TABLE erased_account ADD COLUMN note text",
          "TRUNCATE erased_account",
          "CREATE INDEX intruder ON erased_account (erased_at)",
          "CREATE SCHEMA intruder",
          "SET ROLE " + OWNER);
    }
    assertThat(runtimeRoleScript(POSTGRES.getDatabaseName(), OWNER, APP, "report"))
        .containsExactly("summary|pending=0|foreign=0");
  }

  @Test
  void aTableALaterMigrationCreatesIsCoveredAndAnOlderReleaseStillValidates(@TempDir Path later)
      throws Exception {
    String url = freshDatabase("later_release");
    Files.writeString(
        later.resolve("V9999__runtime_role_later.sql"),
        "CREATE TABLE runtime_role_later (id bigint GENERATED ALWAYS AS IDENTITY, label text);\n");
    Flyway thisRelease = flyway(url, APP, APP_PASSWORD);
    flyway(url, OWNER, OWNER_PASSWORD).migrate();

    DatabaseMigrationMode.VALIDATE.apply(thisRelease);
    assertThat(
            DatabaseMigrations.configure()
                .locations(DatabaseMigrations.LOCATION, "filesystem:" + later.toAbsolutePath())
                .dataSource(url, OWNER, OWNER_PASSWORD)
                .load()
                .migrate()
                .migrationsExecuted)
        .isEqualTo(1);

    try (Connection app = DriverManager.getConnection(url, APP, APP_PASSWORD);
        Statement sql = app.createStatement()) {
      assertThat(sql.executeUpdate("INSERT INTO runtime_role_later (label) VALUES ('covered')"))
          .isEqualTo(1);
      assertThat(sql.executeUpdate("UPDATE runtime_role_later SET label = 'still covered'"))
          .isEqualTo(1);
      assertThat(sql.executeUpdate("DELETE FROM runtime_role_later")).isEqualTo(1);
    }
    DatabaseMigrationMode.VALIDATE.apply(thisRelease);
  }

  @Test
  void theRuntimeRoleRefusesToStartOnASchemaTheStepHasNotMigrated() throws Exception {
    String url = freshDatabase("not_migrated");

    assertThatThrownBy(() -> DatabaseMigrationMode.VALIDATE.apply(flyway(url, APP, APP_PASSWORD)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("backend-migrate");
    assertThatThrownBy(() -> DatabaseMigrationMode.MIGRATE.apply(flyway(url, APP, APP_PASSWORD)))
        .isInstanceOf(FlywayException.class);
    try (Connection superuser = superuser("not_migrated")) {
      assertThat(single(superuser, TABLES)).isEqualTo("0");
    }
  }

  @Test
  void theGaugeReportsWhetherTheLoginMayActAsAnOwner() {
    String url = POSTGRES.getJdbcUrl();

    assertThat(ownershipGauge(url, APP, APP_PASSWORD)).isEqualTo(0.0d);
    assertThat(ownershipGauge(url, OWNER, OWNER_PASSWORD)).isEqualTo(1.0d);
    assertThat(ownershipGauge(url, POSTGRES.getUsername(), POSTGRES.getPassword())).isEqualTo(1.0d);
  }

  @Test
  void theRuntimePasswordReachesNoStatementStatistics() throws Exception {
    try (Connection superuser = superuser(POSTGRES.getDatabaseName());
        PreparedStatement query =
            superuser.prepareStatement(
                "SELECT count(*) FROM pg_stat_statements WHERE strpos(query, ?) > 0")) {
      query.setString(1, APP_PASSWORD);
      try (ResultSet row = query.executeQuery()) {
        assertThat(row.next()).isTrue();
        assertThat(row.getLong(1)).isZero();
      }
    }
  }

  @Test
  void aDatabaseSetUpBeforeTheRuntimeRoleIsGivenItOnce() throws Exception {
    String legacyUrl = legacyDatabaseMigratedByItsOwner();

    List<String> report = runtimeRoleScript(LEGACY_DATABASE, LEGACY_OWNER, LEGACY_APP, "report");
    assertThat(report)
        .contains(
            "pending|role|" + LEGACY_APP + "|missing",
            "pending|database|" + LEGACY_DATABASE + "|CONNECT",
            "pending|schema|public|USAGE",
            "pending|table|public.flyway_schema_history|SELECT, INSERT, UPDATE, DELETE",
            "pending|table|public.erased_account|SELECT, INSERT, UPDATE, DELETE",
            "pending|sequence|public.bank_account_no_seq|USAGE, SELECT, UPDATE",
            "pending|default privileges|tables|SELECT, INSERT, UPDATE, DELETE",
            "pending|default privileges|sequences|USAGE, SELECT, UPDATE",
            "pending|default privileges|routines|EXECUTE",
            "password|role|" + LEGACY_APP + "|unset: run \\password " + LEGACY_APP)
        .noneMatch(line -> line.startsWith("foreign|"))
        .noneMatch(line -> line.contains("pg_stat_statements") || line.contains("gtrgm"));
    String pending = summary(report);

    List<String> apply = runtimeRoleScript(LEGACY_DATABASE, LEGACY_OWNER, LEGACY_APP, "apply");
    assertThat(apply)
        .contains(
            "changed|role|" + LEGACY_APP + "|missing",
            "changed|table|public.erased_account|SELECT, INSERT, UPDATE, DELETE");
    assertThat(summary(apply)).isEqualTo(pending.replace("pending=", "changed="));
    assertThat(runtimeRoleScript(LEGACY_DATABASE, LEGACY_OWNER, LEGACY_APP, "report"))
        .contains("summary|pending=0|foreign=0");
    assertThat(runtimeRoleScript(LEGACY_DATABASE, LEGACY_OWNER, LEGACY_APP, "apply"))
        .contains("summary|changed=0|foreign=0");

    try (Connection superuser = superuser(LEGACY_DATABASE);
        Statement sql = superuser.createStatement()) {
      sql.execute("ALTER ROLE " + LEGACY_APP + " PASSWORD '" + LEGACY_APP_PASSWORD + "'");
      sql.execute("GRANT " + LEGACY_OWNER + " TO " + LEGACY_APP);
    }
    assertThat(runtimeRoleScript(LEGACY_DATABASE, LEGACY_OWNER, LEGACY_APP, "report"))
        .contains(
            "pending|membership|" + LEGACY_OWNER + "|granted by " + POSTGRES.getUsername(),
            "summary|pending=1|foreign=0");
    runtimeRoleScript(LEGACY_DATABASE, LEGACY_OWNER, LEGACY_APP, "apply");

    DatabaseMigrationMode.VALIDATE.apply(flyway(legacyUrl, LEGACY_APP, LEGACY_APP_PASSWORD));
    try (Connection app = DriverManager.getConnection(legacyUrl, LEGACY_APP, LEGACY_APP_PASSWORD)) {
      assertThat(single(app, OWNED_BY_SESSION)).isEqualTo("0");
      assertDataManipulationWorks(app);
      assertRefused(app, "DROP TABLE erased_account", "SET ROLE " + LEGACY_OWNER);
    }
  }

  private static PostgreSQLContainer postgres() {
    PostgreSQLContainer container =
        new PostgreSQLContainer(
                DockerImageName.parse(TestImages.POSTGRES).asCompatibleSubstituteFor("postgres"))
            .withEnv("DB_OWNER_USER", OWNER)
            .withEnv("DB_OWNER_PASSWORD", OWNER_PASSWORD)
            .withEnv("DB_APP_USER", APP)
            .withEnv("DB_APP_PASSWORD", APP_PASSWORD)
            .withCopyFileToContainer(
                MountableFile.forHostPath(RUNTIME_ROLE_SCRIPT), RUNTIME_ROLE_SCRIPT_IN_CONTAINER)
            .withCommand(
                "postgres", "-c", "fsync=off", "-c", "shared_preload_libraries=pg_stat_statements");
    for (String script : INIT_SCRIPT_NAMES) {
      container.withCopyFileToContainer(
          MountableFile.forHostPath(INIT_SCRIPTS.resolve(script)),
          "/docker-entrypoint-initdb.d/" + script);
    }
    return container;
  }

  private static String[] dataSourceArguments(String url) {
    return new String[] {
      "--spring.datasource.url=" + url,
      "--spring.datasource.username=" + OWNER,
      "--spring.datasource.password=" + OWNER_PASSWORD
    };
  }

  private static Flyway flyway(String url, String user, String password) {
    return DatabaseMigrations.configure().dataSource(url, user, password).load();
  }

  private static String urlOf(String database) {
    return POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + database);
  }

  private static Connection superuser(String database) throws SQLException {
    return DriverManager.getConnection(
        urlOf(database), POSTGRES.getUsername(), POSTGRES.getPassword());
  }

  private static String freshDatabase(String database) throws Exception {
    try (Connection superuser = superuser(POSTGRES.getDatabaseName());
        Statement sql = superuser.createStatement()) {
      sql.execute("CREATE DATABASE " + database);
    }
    for (String script : INIT_SCRIPT_NAMES) {
      ExecResult result =
          POSTGRES.execInContainer(
              "psql",
              "-X",
              "-q",
              "-v",
              "ON_ERROR_STOP=1",
              "-U",
              POSTGRES.getUsername(),
              "-d",
              database,
              "-f",
              "/docker-entrypoint-initdb.d/" + script);
      assertThat(result.getExitCode()).as(script + ": " + result.getStderr()).isZero();
    }
    return urlOf(database);
  }

  private static String legacyDatabaseMigratedByItsOwner() throws Exception {
    try (Connection superuser = superuser(POSTGRES.getDatabaseName());
        Statement sql = superuser.createStatement()) {
      sql.execute("CREATE DATABASE " + LEGACY_DATABASE);
      sql.execute(
          "CREATE ROLE " + LEGACY_OWNER + " LOGIN PASSWORD '" + LEGACY_OWNER_PASSWORD + "'");
    }
    try (Connection superuser = superuser(LEGACY_DATABASE);
        Statement sql = superuser.createStatement()) {
      sql.execute("ALTER DATABASE " + LEGACY_DATABASE + " OWNER TO " + LEGACY_OWNER);
      sql.execute("ALTER SCHEMA public OWNER TO " + LEGACY_OWNER);
      sql.execute("CREATE EXTENSION pg_stat_statements WITH SCHEMA public");
    }
    String url = urlOf(LEGACY_DATABASE);
    flyway(url, LEGACY_OWNER, LEGACY_OWNER_PASSWORD).migrate();
    return url;
  }

  private static List<String> runtimeRoleScript(
      String database, String owner, String app, String mode) throws Exception {
    ExecResult result =
        POSTGRES.execInContainer(
            "psql",
            "-X",
            "-U",
            POSTGRES.getUsername(),
            "-d",
            database,
            "-v",
            "owner=" + owner,
            "-v",
            "app=" + app,
            "-v",
            "mode=" + mode,
            "-f",
            RUNTIME_ROLE_SCRIPT_IN_CONTAINER);
    assertThat(result.getExitCode()).as(result.getStderr()).isZero();
    return result.getStdout().lines().filter(line -> !line.isBlank()).toList();
  }

  private static String summary(List<String> lines) {
    return lines.stream().filter(line -> line.startsWith("summary|")).findFirst().orElseThrow();
  }

  private static double ownershipGauge(String url, String user, String password) {
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    new DatabaseLoginOwnershipMetric(
            new JdbcTemplate(new DriverManagerDataSource(url, user, password)), registry)
        .register();
    return registry.get(MetricNames.DATABASE_LOGIN_OWNS_SCHEMA).gauge().value();
  }

  private static void assertDataManipulationWorks(Connection connection) throws SQLException {
    try (Statement sql = connection.createStatement()) {
      assertThat(
              sql.executeUpdate(
                  "INSERT INTO erased_account (id, erased_at) VALUES (gen_random_uuid(), now())"))
          .isEqualTo(1);
      assertThat(sql.executeUpdate("UPDATE erased_account SET erased_at = now()")).isEqualTo(1);
      assertThat(sql.executeUpdate("DELETE FROM erased_account")).isEqualTo(1);
      assertThat(single(connection, "SELECT nextval('bank_account_no_seq') > 0")).isEqualTo("t");
    }
  }

  private static void assertRefused(Connection connection, String... statements) {
    for (String statement : statements) {
      assertThatThrownBy(
              () -> {
                try (Statement sql = connection.createStatement()) {
                  sql.execute(statement);
                }
              })
          .as(statement)
          .isInstanceOfSatisfying(
              SQLException.class,
              refusal -> assertThat(refusal.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE));
    }
  }

  private static String single(Connection connection, String query) throws SQLException {
    try (Statement sql = connection.createStatement();
        ResultSet row = sql.executeQuery(query)) {
      assertThat(row.next()).as(query).isTrue();
      return row.getString(1);
    }
  }
}
