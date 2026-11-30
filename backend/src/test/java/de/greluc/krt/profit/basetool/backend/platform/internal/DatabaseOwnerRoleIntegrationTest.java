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

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * The service owner role of REQ-DATA-050 against the production PostgreSQL image.
 *
 * <p>A fresh cluster is initialised by the shipped init scripts and migrated by Flyway as the owner
 * role; a cluster set up the old way, with the superuser as the service login, is handed to an
 * owner role by the shipped {@code scripts/db-owner-migration.sql}. In both, the owner role runs
 * every migration and refuses what only a superuser may do.
 */
@Testcontainers
@Timeout(300)
class DatabaseOwnerRoleIntegrationTest {

  private static final Path INIT_SCRIPTS = Path.of("../docker/postgres/initdb");
  private static final Path MIGRATION_SCRIPT = Path.of("../scripts/db-owner-migration.sql");
  private static final String MIGRATION_SCRIPT_IN_CONTAINER = "/tmp/db-owner-migration.sql";
  private static final String OWNER = "basetool_backend";
  private static final String OWNER_PASSWORD = "thr0w'away\"pw$%s\\;--";
  private static final String LEGACY_DATABASE = "legacy_basetool";
  private static final String LEGACY_OWNER = "legacy_owner";
  private static final String LEGACY_OWNER_PASSWORD = "legacy-thr0waway-pw";
  private static final String INSUFFICIENT_PRIVILEGE = "42501";
  private static final String DATABASE_OWNER =
      "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = current_database()";
  private static final String PUBLIC_SCHEMA_OWNER =
      "SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'public'";
  private static final String EXTENSIONS =
      "SELECT string_agg(extname, ',' ORDER BY extname) FROM pg_extension"
          + " WHERE extname IN ('btree_gist', 'pg_stat_statements', 'pg_trgm')";
  private static final String ROLE_ATTRIBUTES =
      "SELECT concat_ws(',', rolsuper, rolcreatedb, rolcreaterole, rolreplication, rolbypassrls,"
          + " rolcanlogin) FROM pg_roles WHERE rolname = current_user";
  private static final List<String> LEGACY_OBJECTS =
      List.of(
          "CREATE TABLE legacy_identity (id bigint GENERATED ALWAYS AS IDENTITY, label text)",
          "CREATE VIEW legacy_view AS SELECT id, label FROM legacy_identity",
          "CREATE MATERIALIZED VIEW legacy_matview AS SELECT count(*) AS n FROM legacy_identity",
          "CREATE TYPE legacy_state AS ENUM ('A', 'B')",
          "CREATE DOMAIN legacy_positive AS integer CHECK (VALUE > 0)");

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
              DockerImageName.parse(TestImages.POSTGRES).asCompatibleSubstituteFor("postgres"))
          .withEnv("DB_OWNER_USER", OWNER)
          .withEnv("DB_OWNER_PASSWORD", OWNER_PASSWORD)
          .withCopyFileToContainer(
              MountableFile.forHostPath(INIT_SCRIPTS.resolve("10-service-owner.sql")),
              "/docker-entrypoint-initdb.d/10-service-owner.sql")
          .withCopyFileToContainer(
              MountableFile.forHostPath(INIT_SCRIPTS.resolve("20-backend-extensions.sql")),
              "/docker-entrypoint-initdb.d/20-backend-extensions.sql")
          .withCopyFileToContainer(
              MountableFile.forHostPath(MIGRATION_SCRIPT), MIGRATION_SCRIPT_IN_CONTAINER)
          .withCommand(
              "postgres", "-c", "fsync=off", "-c", "shared_preload_libraries=pg_stat_statements");

  @Test
  void aFreshClusterRunsEveryMigrationAsTheOwnerRoleTheInitScriptCreated() throws Exception {
    String url = POSTGRES.getJdbcUrl();
    Flyway flyway = flyway(url, OWNER, OWNER_PASSWORD);

    flyway.migrate();

    assertThat(flyway.info().pending()).isEmpty();
    assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
    try (Connection owner = DriverManager.getConnection(url, OWNER, OWNER_PASSWORD)) {
      assertOrdinaryRole(owner);
      assertRefusesSuperuserWork(owner);
      assertDataManipulationWorks(owner);
      assertThat(single(owner, DATABASE_OWNER)).isEqualTo(OWNER);
      assertThat(single(owner, PUBLIC_SCHEMA_OWNER)).isEqualTo(OWNER);
      assertThat(single(owner, EXTENSIONS)).isEqualTo("btree_gist,pg_stat_statements,pg_trgm");
    }
    assertThat(migrationScript(POSTGRES.getDatabaseName(), OWNER, "report"))
        .containsExactly("summary|pending=0|foreign=0");
  }

  @Test
  void theOwnerPasswordReachesNoStatementStatistics() throws Exception {
    try (Connection superuser = superuser(POSTGRES.getDatabaseName());
        PreparedStatement query =
            superuser.prepareStatement(
                "SELECT count(*) FROM pg_stat_statements WHERE strpos(query, ?) > 0")) {
      query.setString(1, OWNER_PASSWORD);
      try (ResultSet row = query.executeQuery()) {
        assertThat(row.next()).isTrue();
        assertThat(row.getLong(1)).isZero();
      }
    }
  }

  @Test
  void theGaugeReportsTheLoginItIsReadWith() {
    assertThat(superuserGauge(POSTGRES.getJdbcUrl(), OWNER, OWNER_PASSWORD)).isEqualTo(0.0d);
    assertThat(
            superuserGauge(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()))
        .isEqualTo(1.0d);
  }

  @Test
  void aClusterSetUpTheOldWayIsHandedToTheOwnerRoleOnce() throws Exception {
    try (Connection superuser = superuser(POSTGRES.getDatabaseName());
        Statement sql = superuser.createStatement()) {
      sql.execute("CREATE DATABASE " + LEGACY_DATABASE);
    }
    String legacyUrl = urlOf(LEGACY_DATABASE);
    flyway(legacyUrl, POSTGRES.getUsername(), POSTGRES.getPassword()).migrate();
    try (Connection superuser = superuser(LEGACY_DATABASE);
        Statement sql = superuser.createStatement()) {
      for (String statement : LEGACY_OBJECTS) {
        sql.execute(statement);
      }
    }

    List<String> report = migrationScript(LEGACY_DATABASE, LEGACY_OWNER, "report");
    assertThat(report)
        .contains(
            "pending|role|" + LEGACY_OWNER + "|missing",
            "pending|database|" + LEGACY_DATABASE + "|" + POSTGRES.getUsername(),
            "pending|schema|public|pg_database_owner",
            "pending|table|public.flyway_schema_history|" + POSTGRES.getUsername(),
            "pending|materialized view|public.legacy_matview|" + POSTGRES.getUsername(),
            "pending|domain|public.legacy_positive|" + POSTGRES.getUsername(),
            "password|role|" + LEGACY_OWNER + "|unset: run \\password " + LEGACY_OWNER)
        .noneMatch(line -> line.contains("gtrgm") || line.contains("pg_stat_statements"));
    String pending = summary(report);

    List<String> apply = migrationScript(LEGACY_DATABASE, LEGACY_OWNER, "apply");
    assertThat(apply)
        .contains(
            "changed|role|" + LEGACY_OWNER + "|missing",
            "changed|table|public.flyway_schema_history|" + POSTGRES.getUsername(),
            "changed|view|public.legacy_view|" + POSTGRES.getUsername());
    assertThat(summary(apply)).isEqualTo(pending.replace("pending=", "changed="));
    assertThat(migrationScript(LEGACY_DATABASE, LEGACY_OWNER, "report"))
        .contains("summary|pending=0|foreign=0");
    assertThat(migrationScript(LEGACY_DATABASE, LEGACY_OWNER, "apply"))
        .contains("summary|changed=0|foreign=0");

    try (Connection superuser = superuser(LEGACY_DATABASE);
        Statement sql = superuser.createStatement()) {
      sql.execute("ALTER ROLE " + LEGACY_OWNER + " PASSWORD '" + LEGACY_OWNER_PASSWORD + "'");
    }
    Flyway asOwner = flyway(legacyUrl, LEGACY_OWNER, LEGACY_OWNER_PASSWORD);
    assertThat(asOwner.validateWithResult().validationSuccessful).isTrue();
    assertThat(asOwner.migrate().migrationsExecuted).isZero();
    try (Connection owner =
            DriverManager.getConnection(legacyUrl, LEGACY_OWNER, LEGACY_OWNER_PASSWORD);
        Statement sql = owner.createStatement()) {
      assertOrdinaryRole(owner);
      assertRefusesSuperuserWork(owner);
      assertDataManipulationWorks(owner);
      sql.execute("INSERT INTO legacy_identity (label) VALUES ('after the hand-over')");
      sql.execute("REFRESH MATERIALIZED VIEW legacy_matview");
      sql.execute("ALTER TABLE legacy_identity ADD COLUMN note text");
      assertThat(single(owner, "SELECT n FROM legacy_matview")).isEqualTo("1");
    }
  }

  private static Flyway flyway(String url, String user, String password) {
    return Flyway.configure()
        .dataSource(url, user, password)
        .locations("classpath:db/migration")
        .baselineOnMigrate(true)
        .load();
  }

  private static String urlOf(String database) {
    return POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + database);
  }

  private static Connection superuser(String database) throws SQLException {
    return DriverManager.getConnection(
        urlOf(database), POSTGRES.getUsername(), POSTGRES.getPassword());
  }

  private static List<String> migrationScript(String database, String owner, String mode)
      throws Exception {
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
            "mode=" + mode,
            "-f",
            MIGRATION_SCRIPT_IN_CONTAINER);
    assertThat(result.getExitCode()).as(result.getStderr()).isZero();
    return result.getStdout().lines().filter(line -> !line.isBlank()).toList();
  }

  private static String summary(List<String> lines) {
    return lines.stream().filter(line -> line.startsWith("summary|")).findFirst().orElseThrow();
  }

  private static double superuserGauge(String url, String user, String password) {
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    new DatabaseLoginSuperuserMetric(
            new JdbcTemplate(new DriverManagerDataSource(url, user, password)), registry)
        .register();
    return registry.get(MetricNames.DATABASE_LOGIN_SUPERUSER).gauge().value();
  }

  private static void assertOrdinaryRole(Connection connection) throws SQLException {
    assertThat(single(connection, ROLE_ATTRIBUTES)).isEqualTo("false,false,false,false,false,true");
  }

  private static void assertRefusesSuperuserWork(Connection connection) {
    for (String statement :
        List.of(
            "CREATE ROLE intruder LOGIN",
            "COPY (SELECT 1) TO PROGRAM 'id'",
            "ALTER SYSTEM SET work_mem = '64MB'",
            "CREATE DATABASE intruder")) {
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

  private static void assertDataManipulationWorks(Connection connection) throws SQLException {
    try (Statement sql = connection.createStatement()) {
      assertThat(
              sql.executeUpdate(
                  "INSERT INTO erased_account (id, erased_at) VALUES (gen_random_uuid(), now())"))
          .isEqualTo(1);
      assertThat(sql.executeUpdate("DELETE FROM erased_account")).isEqualTo(1);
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
