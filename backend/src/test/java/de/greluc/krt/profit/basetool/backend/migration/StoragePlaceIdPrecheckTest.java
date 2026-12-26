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

import static de.greluc.krt.profit.basetool.backend.migration.StoragePlaceDatabases.flyway;
import static de.greluc.krt.profit.basetool.backend.migration.StoragePlaceDatabases.object;
import static de.greluc.krt.profit.basetool.backend.migration.StoragePlaceDatabases.place;
import static de.greluc.krt.profit.basetool.backend.migration.StoragePlaceDatabases.uexRow;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Verifies {@code scripts/storage-place-id-precheck.sql} against the schema it runs on before the
 * update (REQ-P4K-115): it finds every state that stops the migration to one id, and finds nothing
 * in a database the migration moves.
 */
@Testcontainers
class StoragePlaceIdPrecheckTest {

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
          DockerImageName.parse(TestImages.POSTGRES).asCompatibleSubstituteFor("postgres"));

  private static final StoragePlaceDatabases DATABASES = new StoragePlaceDatabases(POSTGRES);

  private static final Path SCRIPT = Path.of("../scripts/storage-place-id-precheck.sql");

  /** The last migration of the release the check runs on. */
  private static final String INSTALLED = "520";

  /** The migration that gives a storage place and its starmap object one id. */
  private static final String MIGRATION = "562";

  /** The age from which the check reports a transaction. */
  private static final String OLD = "INTERVAL '1 minute'";

  private static final List<String> FINDINGS =
      List.of(
          "1_place_without_object",
          "2_place_reference_only",
          "3_places_share_object",
          "4_place_guid_differs",
          "5_place_id_is_object_id",
          "6_station_links_elsewhere",
          "7_station_not_referenced",
          "8_unfit_foreign_key",
          "10_old_transaction");

  @BeforeAll
  static void migrateTheTemplate() {
    DATABASES.migrateTheTemplate(INSTALLED);
  }

  @Test
  void aDatabaseTheMigrationMovesHasNoFinding() throws Exception {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    fill(jdbc);

    List<String> report = report(jdbc);

    assertThat(report)
        .containsAll(FINDINGS.stream().map(finding -> finding + "|count=0").toList())
        .contains(
            "8_foreign_keys|count=14",
            "9_rows|location=5",
            "9_rows|starmap_object=6",
            "9_rows|city=3",
            "9_rows|space_station=2",
            "9_rows|terminal=0",
            "9_rows|shop=0",
            "9_rows|open_review_case=0")
        .hasSize(FINDINGS.size() + 8);
    flyway(database, MIGRATION).migrate();
  }

  @Test
  void aPlaceWithoutAnObjectIsFound() throws Exception {
    assertFoundAndStops(
        "1_place_without_object",
        jdbc -> {
          UUID city = uexRow(jdbc, "city", null);
          return List.of(
              "place=%s|city=%s|station=".formatted(place(jdbc, city, null, null), city));
        });
  }

  @Test
  void aReferenceOnlyPlaceIsFound() throws Exception {
    assertFoundAndStops(
        "2_place_reference_only",
        jdbc -> {
          UUID place = place(jdbc, null, null, object(jdbc));
          jdbc.update("UPDATE location SET reference_only = TRUE WHERE id = ?", place);
          return List.of("place=" + place);
        });
  }

  @Test
  void twoPlacesOnOneObjectAreFound() throws Exception {
    assertFoundAndStops(
        "3_places_share_object",
        jdbc -> {
          UUID shared = object(jdbc);
          UUID own = place(jdbc, null, null, shared);
          UUID other = place(jdbc, null, uexRow(jdbc, "space_station", shared), null);
          return List.of(
              "object=%s|place=%s".formatted(shared, own),
              "object=%s|place=%s".formatted(shared, other));
        });
  }

  /** The place's own object is gone, so the exchange names the place by its city's GUID today. */
  @Test
  void aPlaceWhoseGuidWouldChangeIsFound() throws Exception {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    UUID retired = object(jdbc);
    jdbc.update("UPDATE starmap_object SET p4k_deleted_at = now() WHERE id = ?", retired);
    UUID place = place(jdbc, uexRow(jdbc, "city", object(jdbc)), null, retired);

    assertThat(report(jdbc))
        .contains(
            "4_place_guid_differs|count=1",
            "4_place_guid_differs|place=%s|object=%s".formatted(place, retired),
            "6_station_links_elsewhere|count=1");
    assertStops(database);
  }

  @Test
  void aPlaceWithTheIdOfAnObjectIsFound() throws Exception {
    assertFoundAndStops(
        "5_place_id_is_object_id",
        jdbc -> {
          UUID object = object(jdbc);
          UUID place = place(jdbc, null, null, object);
          jdbc.update(
              "INSERT INTO starmap_object (id, p4k_uuid) VALUES (?, gen_random_uuid())", place);
          return List.of("place=%s|object=%s".formatted(place, object));
        });
  }

  @Test
  void aPlaceWhoseStationLinksElsewhereIsFound() throws Exception {
    assertFound(
        "6_station_links_elsewhere",
        jdbc -> {
          UUID object = object(jdbc);
          UUID elsewhere = object(jdbc);
          UUID city = uexRow(jdbc, "city", elsewhere);
          UUID station = uexRow(jdbc, "space_station", object);
          return List.of(
              "place=%s|object=%s|city=%s|city_object=%s|station=%s|station_object=%s"
                  .formatted(
                      place(jdbc, city, station, object),
                      object,
                      city,
                      elsewhere,
                      station,
                      object));
        });
  }

  @Test
  void aStationItsPlaceDoesNotReferenceIsFound() throws Exception {
    assertFound(
        "7_station_not_referenced",
        jdbc -> {
          UUID object = object(jdbc);
          UUID place = place(jdbc, null, null, object);
          UUID city = uexRow(jdbc, "city", object);
          UUID station = uexRow(jdbc, "space_station", object);
          jdbc.update("UPDATE space_station SET is_available_live = TRUE WHERE id = ?", station);
          return List.of(
              "place=%s|object=%s|city=%s|live=".formatted(place, object, city),
              "place=%s|object=%s|station=%s|live=t".formatted(place, object, station));
        });
  }

  @Test
  void aForeignKeyTheMigrationDoesNotExpectIsFound() throws Exception {
    assertFound(
        "8_unfit_foreign_key",
        jdbc -> {
          jdbc.execute(
              """
              ALTER TABLE starmap_object ADD CONSTRAINT uq_pair UNIQUE (id, p4k_uuid);
              CREATE TABLE pair (a UUID, b UUID, c UUID,
                  CONSTRAINT fk_pair FOREIGN KEY (a, b) REFERENCES starmap_object (id, p4k_uuid));
              ALTER TABLE pair ADD CONSTRAINT fk_open
                  FOREIGN KEY (c) REFERENCES starmap_object (id) NOT VALID;
              """);
          return List.of(
              "table=pair|constraint=fk_open|columns=1|validated=f",
              "table=pair|constraint=fk_pair|columns=2|validated=t");
        });
  }

  @Test
  void anOldTransactionIsFound() throws Exception {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    Integer pid = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
    jdbc.execute("BEGIN");

    List<String> report = report(jdbc, script().replace(OLD, "INTERVAL '0 seconds'"));

    assertThat(report)
        .contains("10_old_transaction|count=1")
        .anyMatch(line ->
            line.startsWith(
                "10_old_transaction|pid=%d|state=idle in transaction|seconds=".formatted(pid)));
  }

  @Test
  void theCheckOnlyReadsInOneBoundedTransaction() throws Exception {
    List<String> statements =
        List.of(
            script()
                .lines()
                .filter(line -> !line.startsWith("\\") && !line.startsWith("--"))
                .reduce("", (text, line) -> text + line + "\n")
                .strip()
                .split(";\\R*"));

    assertThat(statements.getFirst())
        .isEqualTo("BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY");
    assertThat(statements.getLast()).isEqualTo("ROLLBACK");
    assertThat(statements)
        .anyMatch(statement -> statement.startsWith("SET LOCAL statement_timeout"))
        .anyMatch(statement -> statement.startsWith("SET LOCAL lock_timeout"));
    assertThat(statements.subList(1, statements.size() - 1))
        .allMatch(statement ->
            statement.startsWith("SET LOCAL ")
                || statement.matches("(?s)(WITH|SELECT) .*\\sLIMIT \\d+"));
    assertThat(script()).containsOnlyOnce(OLD);
  }

  private static void assertFoundAndStops(
      String finding, Function<JdbcTemplate, List<String>> state) throws Exception {
    assertStops(assertFound(finding, state));
  }

  private static void assertStops(SingleConnectionDataSource database) {
    assertThatThrownBy(() -> flyway(database, MIGRATION).migrate())
        .isInstanceOf(FlywayException.class)
        .hasMessageContaining("Storage places cannot share one id with their starmap objects");
  }

  /**
   * Checks that one state gives its finding, with its lines, and no other finding.
   *
   * @param finding the finding
   * @param state brings the state into a filled database and returns the lines it gives
   * @return the database in that state
   */
  private static SingleConnectionDataSource assertFound(
      String finding, Function<JdbcTemplate, List<String>> state) throws Exception {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    fill(jdbc);
    List<String> lines = state.apply(jdbc);

    List<String> report = report(jdbc);

    assertThat(report)
        .contains(finding + "|count=" + lines.size())
        .containsAll(lines.stream().map(line -> finding + "|" + line).toList())
        .containsAll(
            FINDINGS.stream()
                .filter(other -> !other.equals(finding))
                .map(other -> other + "|count=0")
                .toList());
    assertThat(String.join("\n", report)).doesNotContain("Place ", "UEX ");
    return database;
  }

  /** Gives a database a storage place of each kind of link the migration follows. */
  private static void fill(JdbcTemplate jdbc) {
    place(jdbc, null, null, object(jdbc));
    place(jdbc, uexRow(jdbc, "city", object(jdbc)), null, null);
    place(jdbc, null, uexRow(jdbc, "space_station", object(jdbc)), null);
    UUID own = object(jdbc);
    place(jdbc, uexRow(jdbc, "city", own), null, own);
    UUID both = object(jdbc);
    place(jdbc, uexRow(jdbc, "city", both), uexRow(jdbc, "space_station", both), null);
    object(jdbc);
  }

  private static String script() throws Exception {
    return Files.readString(SCRIPT);
  }

  private static List<String> report(JdbcTemplate jdbc) throws Exception {
    return report(jdbc, script());
  }

  private static List<String> report(JdbcTemplate jdbc, String script) throws Exception {
    String database = jdbc.queryForObject("SELECT current_database()", String.class);
    String file = "/tmp/" + database + ".sql";
    POSTGRES.copyFileToContainer(Transferable.of(script), file);
    ExecResult result =
        POSTGRES.execInContainer(
            "psql",
            "-X",
            "-q",
            "-A",
            "-t",
            "-U",
            POSTGRES.getUsername(),
            "-d",
            database,
            "-f",
            file);
    assertThat(result.getExitCode()).as(result.getStderr()).isZero();
    assertThat(result.getStderr()).isEmpty();
    return result.getStdout().lines().toList();
  }
}
