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
import static de.greluc.krt.profit.basetool.backend.migration.StoragePlaceDatabases.insert;
import static de.greluc.krt.profit.basetool.backend.migration.StoragePlaceDatabases.object;
import static de.greluc.krt.profit.basetool.backend.migration.StoragePlaceDatabases.place;
import static de.greluc.krt.profit.basetool.backend.migration.StoragePlaceDatabases.uexRow;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.platform.api.DatabaseMigrationCommand;
import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verifies the migration that gives a storage place and its starmap object one id (REQ-P4K-115,
 * ADR-0480): on a database filled like production no stock row, ship, refinery order or lot key
 * changes its place, every reference to a starmap object keeps its object and the feeds stay
 * silent; a database it cannot move keeps its data and is told the ids.
 */
@Testcontainers
class V562StoragePlaceIdMigrationTest {

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
          DockerImageName.parse(TestImages.POSTGRES).asCompatibleSubstituteFor("postgres"));

  /** The last version before the epic's migrations, at which the databases are filled. */
  private static final String BEFORE = "540";

  /** The migration under test. */
  private static final String MIGRATION = "562";

  /** As many storage places as production holds. */
  private static final int PLACES = 65;

  /** The ways a storage place reaches its starmap object. */
  private static final int LINK_SHAPES = 5;

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private static final StoragePlaceDatabases DATABASES = new StoragePlaceDatabases(POSTGRES);

  /** The tables whose rows name a storage place. */
  private static final List<String> PLACE_TABLES =
      List.of(
          "ship",
          "refinery_order",
          "inventory_item",
          "personal_inventory_item",
          "purchasing_deal_delivery",
          "patch_change_relocation",
          "member_home_location");

  /** The UEX tables whose rows link to a starmap object. */
  private static final List<String> UEX_TABLES =
      List.of(
          "star_system",
          "orbit",
          "planet",
          "moon",
          "city",
          "outpost",
          "space_station",
          "poi",
          "terminal");

  @BeforeAll
  static void migrateTheTemplate() {
    DATABASES.migrateTheTemplate(BEFORE);
  }

  @Test
  void everyPlaceTakesItsObjectsIdOverAndNothingChangesItsPlace() {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    Map<UUID, UUID> objectByPlace = fillLikeProduction(jdbc);
    flyway(database, previous()).migrate();
    final Map<UUID, UUID> guidByObject = guidByObject(jdbc);
    final Map<String, Map<UUID, UUID>> referencesBefore = references(jdbc);
    final Map<String, List<String>> placeRowsBefore = rows(jdbc, PLACE_TABLES);
    final List<String> lotKeysBefore = lotKeys(jdbc);
    final Map<UUID, String> feedReferencesBefore =
        feedReferences(
            jdbc,
            "exchange_location_ref_of(l.name, l.city_id, l.space_station_id, l.starmap_object_id)");
    final List<String> feedBefore = rows(jdbc, "exchange_change");
    final List<String> foreignKeysBefore = foreignKeysToStarmapObjects(jdbc);
    final List<String> placesBefore = places(jdbc);

    flyway(database, MIGRATION).migrate();

    assertThat(objectByPlace).hasSize(PLACES);
    assertThat(guidByObject(jdbc))
        .hasSize(guidByObject.size())
        .containsAllEntriesOf(
            objectByPlace.entrySet().stream()
                .collect(
                    HashMap::new,
                    (guids, place) -> guids.put(place.getKey(), guidByObject.get(place.getValue())),
                    HashMap::putAll));
    assertThat(
            jdbc.queryForList(
                "SELECT id || '>' || canonical_id FROM starmap_object_redirect", String.class))
        .containsExactlyInAnyOrderElementsOf(
            objectByPlace.entrySet().stream().map(e -> e.getValue() + ">" + e.getKey()).toList());

    assertThat(rows(jdbc, PLACE_TABLES)).isEqualTo(placeRowsBefore);
    assertThat(placeRowsBefore.values()).allSatisfy(table -> assertThat(table).isNotEmpty());
    assertThat(lotKeys(jdbc)).isEqualTo(lotKeysBefore).isNotEmpty();
    assertThat(places(jdbc)).isEqualTo(placesBefore);

    assertThat(references(jdbc)).isEqualTo(referencesBefore);
    assertThat(referencesBefore.keySet())
        .contains(UEX_TABLES.stream().map(t -> t + ".starmap_object_id").toArray(String[]::new))
        .contains(
            "shop.starmap_object_id",
            "starmap_storage_proposal_dismissal.starmap_object_id",
            "starmap_object.parent_id",
            "starmap_object.storage_inventory_id");
    Set<UUID> movedGuids = new HashSet<>();
    objectByPlace.values().forEach(object -> movedGuids.add(guidByObject.get(object)));
    assertThat(referencesBefore)
        .allSatisfy((reference, objects) ->
            assertThat(objects.values()).as(reference).containsAnyElementsOf(movedGuids));
    assertThat(foreignKeysToStarmapObjects(jdbc))
        .containsAll(foreignKeysBefore.stream().filter(fk -> !fk.startsWith("location ")).toList());

    assertThat(
            feedReferences(
                jdbc, "exchange_location_ref_of(l.name, l.city_id," + " l.space_station_id, l.id)"))
        .isEqualTo(feedReferencesBefore)
        .hasSize(PLACES);
    assertThat(rows(jdbc, "exchange_change")).isEqualTo(feedBefore).isNotEmpty();
  }

  @Test
  void aReviewCaseKeepsNamingItsStarmapObject() {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    UUID object = object(jdbc);
    UUID place = place(jdbc, null, null, object);
    UUID unplaced = object(jdbc);
    UUID run = run(jdbc);
    UUID onPlace = reviewCase(jdbc, run, object, unplaced);
    UUID onOther = reviewCase(jdbc, run, unplaced, object);

    flyway(database, MIGRATION).migrate();

    assertThat(
            jdbc.queryForMap(
                "SELECT row_id, other_row_id FROM p4k_review_case WHERE id = ?", onPlace))
        .containsEntry("row_id", place)
        .containsEntry("other_row_id", unplaced);
    assertThat(
            jdbc.queryForMap(
                "SELECT row_id, other_row_id FROM p4k_review_case WHERE id = ?", onOther))
        .containsEntry("row_id", unplaced)
        .containsEntry("other_row_id", place);
  }

  /** An attested reference stays attested under the moved id, so the exchange keeps serving it. */
  @Test
  void anAttestedReferenceKeepsItsOriginUnderTheMovedId() {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    UUID object = object(jdbc);
    UUID place = place(jdbc, null, null, object);
    P4kValueOrigins origins =
        P4kValueOrigins.NONE
            .confirm("parent_id", object, object, P4kValueOrigin.UNENCRYPTED)
            .confirm("storage_inventory_id", object, object, P4kValueOrigin.ENCRYPTED)
            .confirm("type", "Station", "Station", P4kValueOrigin.UNENCRYPTED);
    UUID child = object(jdbc);
    jdbc.update(
        "UPDATE starmap_object SET parent_id = ?, storage_inventory_id = ?, type = 'Station',"
            + " p4k_value_origins = ?::jsonb WHERE id = ?",
        object,
        object,
        JSON.writeValueAsString(origins),
        child);
    UUID overwritten = object(jdbc);
    UUID another = UUID.randomUUID();
    jdbc.update(
        "UPDATE starmap_object SET parent_id = ?, p4k_value_origins = ?::jsonb WHERE id = ?",
        object,
        JSON.writeValueAsString(
            P4kValueOrigins.NONE.confirm(
                "parent_id", another, another, P4kValueOrigin.UNENCRYPTED)),
        overwritten);
    UUID shop = shop(jdbc, object);
    jdbc.update(
        "UPDATE shop SET p4k_value_origins = ?::jsonb WHERE id = ?",
        JSON.writeValueAsString(
            P4kValueOrigins.NONE.confirm(
                "starmap_object_id", object, object, P4kValueOrigin.ENCRYPTED)),
        shop);

    flyway(database, MIGRATION).migrate();

    P4kValueOrigins moved = origins(jdbc, "starmap_object", child);
    assertThat(moved.originOf("parent_id", place)).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(moved.originOf("storage_inventory_id", place)).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(moved.originOf("type", "Station")).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(origins(jdbc, "starmap_object", overwritten).originOf("parent_id", place)).isNull();
    assertThat(origins(jdbc, "shop", shop).originOf("starmap_object_id", place))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void anUnlinkedPlaceStopsTheMigration() {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    UUID unlinked = place(jdbc, uexRow(jdbc, "city", null), null, null);
    place(jdbc, null, null, object(jdbc));

    assertStops(database, "storage places without a starmap object: " + unlinked);
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void theMigrationStepTellsTheOperatorWhatToDo(CapturedOutput output) {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    UUID unlinked = place(jdbc, uexRow(jdbc, "city", null), null, null);

    assertThatThrownBy(() ->
            DatabaseMigrationCommand.run(
                "--spring.datasource.url=" + database.getUrl(),
                "--spring.datasource.username=" + database.getUsername(),
                "--spring.datasource.password=" + database.getPassword()))
        .isInstanceOf(FlywayException.class)
        .hasMessageContaining(unlinked.toString());

    assertThat(output)
        .contains("Nothing was changed. RELEASE_1.31.0_PRODUCTION_RUNBOOK.md in the repository");
  }

  @Test
  void twoPlacesOnOneObjectStopTheMigration() {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    UUID shared = object(jdbc);
    UUID own = place(jdbc, null, null, shared);
    UUID throughStation = place(jdbc, null, uexRow(jdbc, "space_station", shared), null);

    assertStops(
        database,
        "storage places sharing starmap object " + shared + ": ",
        own.toString(),
        throughStation.toString());
  }

  @Test
  void aReferenceOnlyPlaceStopsTheMigration() {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    UUID marked = place(jdbc, null, null, object(jdbc));
    jdbc.update("UPDATE location SET reference_only = TRUE WHERE id = ?", marked);

    assertStops(database, "storage places marked reference_only: " + marked);
  }

  /** The place's own object is gone, so the exchange names the place by its city's GUID today. */
  @Test
  void aPlaceThatWouldChangeItsGuidStopsTheMigration() {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    UUID retired = object(jdbc);
    jdbc.update("UPDATE starmap_object SET p4k_deleted_at = now() WHERE id = ?", retired);
    UUID place = place(jdbc, uexRow(jdbc, "city", object(jdbc)), null, retired);

    assertStops(database, "storage places whose GUID is not their starmap object's: " + place);
  }

  @Test
  void aPlaceWithTheIdOfAnObjectStopsTheMigration() {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    UUID place = place(jdbc, null, null, object(jdbc));
    jdbc.update("INSERT INTO starmap_object (id, p4k_uuid) VALUES (?, gen_random_uuid())", place);

    assertStops(database, "storage places whose id is already a starmap object's: " + place);
  }

  @Test
  void everyProblemIsNamedAtOnce() {
    SingleConnectionDataSource database = DATABASES.create();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    fillLikeProduction(jdbc);
    UUID unlinked = place(jdbc, uexRow(jdbc, "city", null), null, null);
    UUID shared = object(jdbc);
    UUID first = place(jdbc, null, null, shared);
    UUID second = place(jdbc, uexRow(jdbc, "city", shared), null, null);
    UUID marked = place(jdbc, null, null, object(jdbc));
    jdbc.update("UPDATE location SET reference_only = TRUE WHERE id = ?", marked);

    assertStops(
        database,
        unlinked.toString(),
        shared.toString(),
        first.toString(),
        second.toString(),
        marked.toString());
  }

  @Test
  void theDatabaseRefusesAPlaceWithoutAnObjectOfItsId() {
    SingleConnectionDataSource database = DATABASES.create();
    flyway(database, MIGRATION).migrate();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    UUID object = object(jdbc);

    assertThatThrownBy(() ->
            jdbc.update("INSERT INTO location (id, name) VALUES (?, 'Nowhere')", UUID.randomUUID()))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("fk_location_starmap_object");

    jdbc.update("INSERT INTO location (id, name) VALUES (?, 'Somewhere')", object);
    assertThatThrownBy(() -> jdbc.update("DELETE FROM starmap_object WHERE id = ?", object))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("fk_location_starmap_object");
  }

  /**
   * Checks that the migration fails naming what it found, and leaves schema and data as they were.
   *
   * @param database the filled database
   * @param named what the failure names
   */
  private static void assertStops(SingleConnectionDataSource database, String... named) {
    flyway(database, previous()).migrate();
    JdbcTemplate jdbc = new JdbcTemplate(database);
    List<String> tables = new ArrayList<>(PLACE_TABLES);
    tables.addAll(UEX_TABLES);
    tables.addAll(List.of("location", "starmap_object", "exchange_change"));
    Map<String, List<String>> before = rows(jdbc, tables);
    List<String> foreignKeys = foreignKeysToStarmapObjects(jdbc);

    assertThatThrownBy(() -> flyway(database, MIGRATION).migrate())
        .isInstanceOf(FlywayException.class)
        .hasMessageContainingAll(named)
        .hasMessageContaining("RELEASE_1.31.0_PRODUCTION_RUNBOOK.md");

    assertThat(rows(jdbc, tables)).isEqualTo(before);
    assertThat(foreignKeysToStarmapObjects(jdbc)).isEqualTo(foreignKeys);
    assertThat(jdbc.queryForObject("SELECT to_regclass('starmap_object_redirect')", String.class))
        .isNull();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version = ?",
                Integer.class,
                MIGRATION))
        .isZero();
  }

  /**
   * Fills a database like production: every place on exactly one object, reached by the place's own
   * link, its city, its space station, its own link and its city, or its city and its space
   * station; with stock, ships and orders at each place and every kind of reference to its object.
   *
   * @param jdbc the database
   * @return the object of each place
   */
  private static Map<UUID, UUID> fillLikeProduction(JdbcTemplate jdbc) {
    UUID member = insert(jdbc, "app_user", "username", "Member " + UUID.randomUUID());
    UUID unit = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO org_unit (id, kind, name, shorthand) VALUES (?, 'SPECIAL_COMMAND', ?, ?)",
        unit,
        "Unit " + unit,
        unit.toString().substring(0, 8));
    UUID material = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material (id, name, type) VALUES (?, ?, 'RAW')", material, "M " + material);
    UUID shipType = insert(jdbc, "ship_type", "name", "Hull " + UUID.randomUUID());
    Map<UUID, UUID> objectByPlace = new HashMap<>();
    for (int i = 0; i < PLACES; i++) {
      UUID object = object(jdbc);
      UUID place =
          switch (i % LINK_SHAPES) {
            case 0 -> place(jdbc, null, null, object);
            case 1 -> place(jdbc, uexRow(jdbc, "city", object), null, null);
            case 2 -> place(jdbc, null, uexRow(jdbc, "space_station", object), null);
            case 3 -> place(jdbc, uexRow(jdbc, "city", object), null, object);
            default ->
                place(
                    jdbc,
                    uexRow(jdbc, "city", object),
                    uexRow(jdbc, "space_station", object),
                    null);
          };
      objectByPlace.put(place, object);
      for (String table : UEX_TABLES) {
        uexRow(jdbc, table, object);
      }
      shop(jdbc, object);
      jdbc.update(
          "INSERT INTO starmap_storage_proposal_dismissal (starmap_object_id) VALUES (?)", object);
      jdbc.update(
          "UPDATE starmap_object SET parent_id = ?, storage_inventory_id = ? WHERE id = ?",
          object,
          object,
          object(jdbc));
      holdings(jdbc, place, member, unit, material, shipType);
    }
    for (String table : UEX_TABLES) {
      uexRow(jdbc, table, object(jdbc));
      uexRow(jdbc, table, null);
    }
    return objectByPlace;
  }

  private static void holdings(
      JdbcTemplate jdbc, UUID place, UUID member, UUID unit, UUID material, UUID shipType) {
    jdbc.update(
        "INSERT INTO ship (id, ship_type_id, owner_id, location_id) VALUES (?, ?, ?, ?)",
        UUID.randomUUID(),
        shipType,
        member,
        place);
    jdbc.update(
        "INSERT INTO refinery_order (id, owner_id, location_id, last_changed_at)"
            + " VALUES (?, ?, ?, now())",
        UUID.randomUUID(),
        member,
        place);
    jdbc.update(
        "INSERT INTO inventory_item (id, user_id, location_id, material_id, quality, amount,"
            + " personal) VALUES (?, ?, ?, ?, 700, 3, TRUE)",
        UUID.randomUUID(),
        member,
        place,
        material);
    jdbc.update(
        "INSERT INTO inventory_item (id, user_id, location_id, material_id, quality, amount,"
            + " personal, owning_org_unit_id) VALUES (?, ?, ?, ?, 800, 5, FALSE, ?)",
        UUID.randomUUID(),
        member,
        place,
        material,
        unit);
    jdbc.update(
        "INSERT INTO personal_inventory_item (id, created_at, updated_at, owner_user_id, name,"
            + " location_name_snapshot, quantity, location_id)"
            + " VALUES (?, now(), now(), ?, 'Medpen', 'Place', 2, ?)",
        UUID.randomUUID(),
        member,
        place);
    UUID resident = insert(jdbc, "app_user", "username", "Resident " + UUID.randomUUID());
    jdbc.update(
        "INSERT INTO member_home_location (user_id, location_id) VALUES (?, ?)", resident, place);
    jdbc.execute(
        """
        SET session_replication_role = replica;
        INSERT INTO patch_change_relocation (patch_change_id, user_id, home_location_id, chosen_by,
                                             relocated_at, rows_moved, ships_moved)
        VALUES (gen_random_uuid(), '%1$s', '%2$s', 'SELF', now(), 1, 1);
        INSERT INTO purchasing_deal_delivery (id, deal_id, amount, status, location_id)
        VALUES (gen_random_uuid(), gen_random_uuid(), 1, 'RECORDED', '%2$s');
        RESET session_replication_role;
        """
            .formatted(resident, place));
  }

  /** Reads the GUID of every starmap object. */
  private static Map<UUID, UUID> guidByObject(JdbcTemplate jdbc) {
    Map<UUID, UUID> guids = new HashMap<>();
    jdbc.query(
        "SELECT id, p4k_uuid FROM starmap_object",
        row -> {
          guids.put(row.getObject(1, UUID.class), row.getObject(2, UUID.class));
        });
    return guids;
  }

  /**
   * Reads, for every column with a foreign key to a starmap object, the GUID each row refers to; a
   * row of a starmap object or a dismissal is named by its object's GUID, whose id may move.
   *
   * @param jdbc the database
   * @return the GUIDs by row, by table and column
   */
  private static Map<String, Map<UUID, UUID>> references(JdbcTemplate jdbc) {
    Map<String, Map<UUID, UUID>> references = new HashMap<>();
    jdbc.query(
        """
        SELECT con.conrelid::regclass::text, att.attname
          FROM pg_constraint con
          JOIN pg_attribute att ON att.attrelid = con.conrelid AND att.attnum = con.conkey[1]
         WHERE con.contype = 'f' AND con.confrelid = 'starmap_object'::regclass
           AND con.conrelid <> 'location'::regclass
           AND con.conrelid IS DISTINCT FROM to_regclass('starmap_object_redirect')
        """,
        fk -> {
          String table = fk.getString(1);
          String column = fk.getString(2);
          String key =
              switch (table) {
                case "starmap_object" -> "t.p4k_uuid";
                case "starmap_storage_proposal_dismissal" -> "o.p4k_uuid";
                default -> "t.id";
              };
          Map<UUID, UUID> guids = new HashMap<>();
          jdbc.query(
              "SELECT %s, o.p4k_uuid FROM %s t JOIN starmap_object o ON o.id = t.%s"
                  .formatted(key, table, column),
              row -> {
                guids.put(row.getObject(1, UUID.class), row.getObject(2, UUID.class));
              });
          references.put(table + "." + column, guids);
        });
    return references;
  }

  /** The serialised rows of some tables, by table. */
  private static Map<String, List<String>> rows(JdbcTemplate jdbc, List<String> tables) {
    Map<String, List<String>> rows = new HashMap<>();
    tables.forEach(table -> rows.put(table, rows(jdbc, table)));
    return rows;
  }

  private static List<String> rows(JdbcTemplate jdbc, String table) {
    return jdbc.queryForList(
        "SELECT to_jsonb(t)::text FROM %s t ORDER BY 1".formatted(table), String.class);
  }

  /** What an administrator curates of each place. */
  private static List<String> places(JdbcTemplate jdbc) {
    return jdbc.queryForList(
        """
        SELECT concat_ws('|', id, version, updated_at, name, description, city_id,
                         space_station_id, hidden, is_home_location)
          FROM location ORDER BY id
        """,
        String.class);
  }

  private static List<String> lotKeys(JdbcTemplate jdbc) {
    return jdbc.queryForList(
        """
        SELECT id || ' ' || exchange_stock_lot_key(material_id, game_item_id, location_id, quality,
                                                   stolen)
          FROM inventory_item ORDER BY id
        """,
        String.class);
  }

  /** The location reference the feeds serialise for each place. */
  private static Map<UUID, String> feedReferences(JdbcTemplate jdbc, String reference) {
    Map<UUID, String> references = new HashMap<>();
    jdbc.query(
        "SELECT l.id, " + reference + "::text FROM location l",
        row -> {
          references.put(row.getObject(1, UUID.class), row.getString(2));
        });
    return references;
  }

  private static List<String> foreignKeysToStarmapObjects(JdbcTemplate jdbc) {
    return jdbc.queryForList(
        """
        SELECT conrelid::regclass || ' ' || conname || ' ' || pg_get_constraintdef(oid)
          FROM pg_constraint
         WHERE contype = 'f' AND confrelid = 'starmap_object'::regclass
         ORDER BY 1
        """,
        String.class);
  }

  private static P4kValueOrigins origins(JdbcTemplate jdbc, String table, UUID id) {
    return JSON.readValue(
        jdbc.queryForObject(
            "SELECT p4k_value_origins::text FROM %s WHERE id = ?".formatted(table),
            String.class,
            id),
        P4kValueOrigins.class);
  }

  private static UUID shop(JdbcTemplate jdbc, UUID object) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO shop (id, shop_key, p4k_uuid, starmap_object_id) VALUES (?, ?, ?, ?)",
        id,
        "shop-" + id,
        UUID.randomUUID(),
        object);
    return id;
  }

  private static UUID run(JdbcTemplate jdbc) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO p4k_import_run (id, channel, build_branch, build_version, change_number,
                                    build_id, created_by, applied_at)
        VALUES (?, 'LIVE', 'sc-alpha-4.5.0', '4.5.0', 1, 'build', gen_random_uuid(), now())
        """,
        id);
    return id;
  }

  private static UUID reviewCase(JdbcTemplate jdbc, UUID run, UUID row, UUID otherRow) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO p4k_review_case (id, kind, guid, reason, first_run_id, last_run_id, row_id,
                                     other_row_id)
        VALUES (?, 'STARMAP_OBJECT', gen_random_uuid(), 'STORAGE_REGISTRATION_GONE', ?, ?, ?, ?)
        """,
        id,
        run,
        run,
        row,
        otherRow);
    return id;
  }

  /** The version before the migration under test. */
  private static String previous() {
    return String.valueOf(Integer.parseInt(MIGRATION) - 1);
  }
}
