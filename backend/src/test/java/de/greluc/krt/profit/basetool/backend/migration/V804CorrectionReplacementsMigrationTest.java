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

import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Verifies which applied corrections still describe a stored value after an upgrade. */
@Testcontainers
class V804CorrectionReplacementsMigrationTest {

  @Container
  private final PostgreSQLContainer postgres =
      new PostgreSQLContainer(
          DockerImageName.parse(TestImages.POSTGRES).asCompatibleSubstituteFor("postgres"));

  private final UUID curator = UUID.randomUUID();
  private DriverManagerDataSource source;
  private JdbcTemplate jdbc;

  @BeforeEach
  void setUp() {
    source =
        new DriverManagerDataSource(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    migrateTo("799");
    jdbc = new JdbcTemplate(source);
  }

  @Test
  void matchesLargeReportsWithinTheStatementBudget() {
    UUID run = importRun();
    int items = 1_250;
    jdbc.update(
        """
        WITH items AS MATERIALIZED (
            SELECT gen_random_uuid() AS guid FROM generate_series(1, ?)
        ), corrections AS (
            INSERT INTO p4k_correction (id, created_at, updated_at, kind, record_guid, field_path,
                       source, corrected_value, last_seen_raw_value, reason_de, reason_en,
                       created_by, last_applied_run_id)
            SELECT gen_random_uuid(), now(), now(), 'ITEM', guid, path,
                   'CURATOR', '2', '1', 'Grund.', 'Reason.', ?, ?
            FROM items CROSS JOIN (VALUES ('grade'), ('ports.ports[0].maxSize')) AS fields(path)
            RETURNING record_guid, field_path, last_applied_run_id
        )
        INSERT INTO p4k_import_change (id, run_id, kind, guid, change_type, field_name,
                                       position, old_value, new_value)
        SELECT gen_random_uuid(), last_applied_run_id, 'ITEM', record_guid, 'CORRECTED', field_path,
               row_number() OVER (ORDER BY record_guid, field_path) - 1, '1',
               CASE field_path WHEN 'grade' THEN '3' ELSE '2' END
        FROM corrections
        """,
        items,
        curator,
        run);
    jdbc.execute("ANALYZE p4k_correction");
    jdbc.execute("ANALYZE p4k_import_change");
    Properties options = new Properties();
    options.setProperty("options", "-c statement_timeout=30s");
    source.setConnectionProperties(options);

    migrateTo("805");

    assertThat(
            jdbc.queryForMap(
                """
                SELECT count(*) FILTER (WHERE field_path = 'grade' AND replacement_pending
                                             AND placement_path IS NULL) AS pending,
                       count(*) FILTER (WHERE field_path = 'ports.ports[0].maxSize'
                                             AND NOT replacement_pending AND placement_path = field_path) AS placed
                FROM p4k_correction
                """))
        .containsEntry("pending", (long) items)
        .containsEntry("placed", (long) items);
  }

  @Test
  void onlyAValueChangeAfterTheLastApplyIsPending() {
    UUID run = importRun();
    UUID pending = grade(run);
    UUID applied = grade(run);
    UUID explained = grade(run);
    edit(pending, "correctedValue,reasonDe", 1);
    edit(pending, "reasonEn", 2);
    edit(applied, "correctedValue", -1);
    edit(explained, "reasonDe,evidenceUrl", 1);

    migrateTo("latest");

    assertThat(pendingIds()).containsExactly(pending);
    assertThat(
            jdbc.queryForObject(
                "SELECT last_applied_run_id FROM p4k_correction WHERE id = ?", UUID.class, pending))
        .isEqualTo(run);
  }

  @Test
  void aLaterStepCanHideOnlyAnOverlappingMarkerOfTheSameRecordAndRun() {
    UUID run = importRun();
    UUID item = UUID.randomUUID();
    UUID tag = step(run, item, 0, "tags.tags[0]", null, "\"old\"", "\"new\"");
    step(run, item, 1, "tags.tags[1]", null, "\"other\"", "\"kept\"");
    UUID nested = step(run, item, 2, "ports.ports[2].maxSize", null, "1", "3");
    step(run, item, 3, "ports.ports[1].maxSize", null, "2", "4");
    UUID named = step(run, item, 4, "ports.ports[name=Gun.A].minSize", null, "0", "1");
    step(run, item, 5, "ports.ports[0].minSize", null, "0", "2");
    UUID parent = step(run, item, 6, "ports.ports[2]", null, "{}", "{\"name\":\"Gun.B\"}");
    jdbc.update("UPDATE p4k_correction SET lifted_at = now() WHERE id = ?", parent);
    step(run, item, 7, "tags.tags", 0, "\"old\"", "null");
    step(run, UUID.randomUUID(), 8, "tags.tags[0]", null, "\"x\"", "\"y\"");
    step(importRun(), item, 9, "tags.tags", 1, "\"other\"", "null");

    UUID ports = UUID.randomUUID();
    UUID shifted = step(run, ports, 10, "ports.ports[1].portTags[0]", null, "\"old\"", "\"new\"");
    step(run, ports, 11, "ports.ports[1].portTags[1]", null, "\"other\"", "\"kept\"");
    step(run, ports, 12, "ports.ports[2].portTags[0]", null, "\"old\"", "\"kept\"");
    step(run, ports, 13, "ports.ports", 0, "{}", "null");
    UUID movedToFirst = step(run, ports, 14, "ports.ports[0].portTags", 0, "\"old\"", "null");

    UUID separatePorts = UUID.randomUUID();
    step(run, separatePorts, 15, "ports.ports[0].portTags[1]", null, "\"old\"", "\"survives\"");
    step(run, separatePorts, 16, "ports.ports[1].portTags", 0, "\"other\"", "null");
    step(run, separatePorts, 17, "ports.ports[0].portTags", 0, "\"first\"", "null");

    UUID survivingPort = UUID.randomUUID();
    step(run, survivingPort, 18, "ports.ports[1].portTags[0]", null, "\"a\"", "\"b\"");
    step(run, survivingPort, 19, "ports.ports", 0, "{}", "null");
    UUID movedToSecond =
        step(run, survivingPort, 20, "ports.ports[1].portTags", 0, "\"a\"", "null");

    UUID mixed = UUID.randomUUID();
    UUID replacedTag = step(run, mixed, 21, "ports.ports[0].portTags[1]", null, "\"y\"", "\"z\"");
    UUID firstRemoval =
        step(run, mixed, 22, "ports.ports[name=Gun.A].portTags", 0, "\"x\"", "null");
    UUID uncertainRemoval = step(run, mixed, 23, "ports.ports[0].portTags", 0, "\"x\"", "null");

    UUID recipe = UUID.randomUUID();
    step(run, recipe, 24, "tiers[1].mandatory.options[0].slot", null, "\"A\"", "\"B\"");
    step(
        run,
        recipe,
        25,
        "tiers[0].mandatory.options[slot=B].options[0].quantityScu",
        null,
        "2",
        "3");

    migrateTo("804");
    assertThat(pendingIds()).isEmpty();

    migrateTo("latest");

    assertThat(pendingIds())
        .doesNotContain(firstRemoval)
        .containsExactlyInAnyOrder(
            tag,
            nested,
            named,
            shifted,
            movedToFirst,
            movedToSecond,
            replacedTag,
            uncertainRemoval);
    assertThat(
            jdbc.queryForObject(
                "SELECT last_seen_raw_value FROM p4k_correction WHERE id = ?", String.class, tag))
        .isEqualTo("\"old\"");
  }

  @Test
  void retainedReportsIdentifyChangedTargetsEvenWithoutAnAuditEvent() {
    UUID run = importRun();
    UUID number = grade(run);
    replace(number, "10");
    UUID tag = step(run, UUID.randomUUID(), 1, "tags.tags", 2, "\"old\"", "\"new\"");
    replace(tag, "\"edited\"");
    String prefix = "\"" + "🛰".repeat(127);
    UUID item = UUID.randomUUID();
    step(run, item, 2, "className", null, "\"old\"", prefix + "tail\"");
    UUID changed = step(run, UUID.randomUUID(), 3, "className", null, "\"old\"", prefix + "tail\"");
    replace(changed, "\"different\"");
    jdbc.update(
        "UPDATE p4k_import_change SET new_value = ? WHERE run_id = ? AND field_name = 'className'",
        prefix,
        run);
    step(run, item, 4, "name.en", null, "\"original\"", "\"translated\"");
    jdbc.update(
        """
        UPDATE p4k_import_change SET old_value = NULL, new_value = NULL
        WHERE run_id = ? AND field_name = 'name.en'
        """,
        run);

    migrateTo("latest");

    assertThat(pendingIds()).containsExactlyInAnyOrder(number, tag, changed);
  }

  @Test
  void distinctNamedSiblingsStayVisibleUnlessTheirIdentityOrTargetChanged() {
    UUID run = importRun();
    UUID distinct = UUID.randomUUID();
    UUID edited = UUID.randomUUID();
    UUID renamed = UUID.randomUUID();
    UUID replaced = UUID.randomUUID();
    UUID mixed = UUID.randomUUID();
    String first = "ports.ports[name=Gun.A].maxSize";
    String second = "ports.ports[name=Gun.B].maxSize";
    step(run, distinct, 0, first, null, "1", "3");
    step(run, distinct, 1, second, null, "2", "4");
    UUID audited = step(run, edited, 2, first, null, "1", "3");
    edit(audited, "correctedValue", 1);
    step(run, edited, 3, second, null, "2", "4");
    UUID stale = step(run, renamed, 4, first, null, "1", "3");
    step(run, renamed, 5, "ports.ports[0].name", null, "\"Gun.A\"", "\"Gun.B\"");
    UUID redirectedByName = step(run, renamed, 6, second, null, "3", "4");
    UUID enclosed = step(run, replaced, 7, first, null, "1", "3");
    step(run, replaced, 8, "ports.ports", 0, "{}", "{\"name\":\"Gun.B\"}");
    UUID redirectedByEntry = step(run, replaced, 9, second, null, "3", "4");
    UUID ambiguous = step(run, mixed, 10, first, null, "1", "3");
    UUID alsoAmbiguous = step(run, mixed, 11, second, null, "2", "4");
    step(run, mixed, 12, "ports.ports[ordinal=1].maxSize", null, "3", "5");
    UUID swapped = UUID.randomUUID();
    step(run, swapped, 13, "ports.ports[0].name", null, "\"Gun.A\"", "\"Gun.C\"");
    step(run, swapped, 14, "ports.ports[1].name", null, "\"Gun.B\"", "\"Gun.A\"");
    UUID redirected = step(run, swapped, 15, first, null, "1", "3");

    migrateTo("latest");

    assertThat(pendingIds())
        .containsExactlyInAnyOrder(
            audited,
            stale,
            enclosed,
            ambiguous,
            alsoAmbiguous,
            redirected,
            redirectedByName,
            redirectedByEntry);
  }

  private void replace(UUID correction, String target) {
    jdbc.update("UPDATE p4k_correction SET corrected_value = ? WHERE id = ?", target, correction);
  }

  @Test
  void onlyUnambiguousListPositionsAreReusedForExchangeOnUpgrade() {
    UUID run = importRun();
    UUID item = UUID.randomUUID();
    String path = "ports.ports[1].maxSize";
    UUID moved = step(run, item, 0, path, null, "2", "4");
    step(run, item, 1, "ports.ports", 0, "{}", "null");
    UUID stable = step(run, UUID.randomUUID(), 2, path, null, "3", "5");
    UUID guarded = UUID.randomUUID();
    UUID uncertain = step(run, guarded, 4, path, null, "3", "5");
    jdbc.update(
        "INSERT INTO game_item (id, name, kind, p4k_uuid, p4k_seen_run_id) VALUES (?, 'Item',"
            + " 'ARMOR', ?, ?)",
        guarded,
        guarded,
        run);
    jdbc.update(
        """
        INSERT INTO game_item_port (game_item_id, container, ordinal, name, types, flags, port_tags, required_tags)
        VALUES (?, 0, 0, 'retained', '{}', '{}', '{}', '{}')
        """,
        guarded);
    UUID renamed =
        step(
            run,
            UUID.randomUUID(),
            3,
            "ports.ports[name=Gun.A].name",
            null,
            "\"Gun.A\"",
            "\"Gun.B\"");

    migrateTo("latest");

    assertThat(pendingIds()).isEmpty();
    assertThat(placement(stable)).isEqualTo(path);
    assertThat(placement(uncertain)).isNull();
    assertThat(placement(moved)).isNull();
    assertThat(placement(renamed)).isNull();
  }

  @Test
  void aDroppedSlotOrReorderedPortMakesStoredIndicesUncertain() {
    UUID run = importRun();
    UUID cargo = UUID.randomUUID();
    UUID slot = step(run, cargo, 0, "cargoContainers[0].slot", null, "\"slot\"", "null");
    UUID following =
        step(run, cargo, 1, "cargoContainers[1].entityClassGuid", null, "\"a\"", "\"b\"");
    UUID item = UUID.randomUUID();
    step(run, item, 2, "ports.ports", 0, "{\"ordinal\":0}", "{\"ordinal\":4}");
    UUID shifted = step(run, item, 3, "ports.ports[1].maxSize", null, "2", "4");
    UUID rawSlot =
        step(
            run,
            UUID.randomUUID(),
            4,
            "cargoContainers[1].entityClassGuid",
            null,
            "\"a\"",
            "\"b\"");

    migrateTo("latest");

    assertThat(pendingIds()).isEmpty();
    assertThat(
            Arrays.asList(
                placement(slot), placement(following), placement(shifted), placement(rawSlot)))
        .containsOnlyNulls();
  }

  private @Nullable String placement(UUID id) {
    return jdbc.queryForObject(
        "SELECT placement_path FROM p4k_correction WHERE id = ?", String.class, id);
  }

  private void migrateTo(String version) {
    Flyway.configure().dataSource(source).target(version).load().migrate();
  }

  private @NotNull List<UUID> pendingIds() {
    return jdbc.queryForList("SELECT id FROM p4k_correction WHERE replacement_pending", UUID.class);
  }

  private @NotNull UUID importRun() {
    UUID run = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO p4k_import_run (id, channel, build_branch, build_version, change_number,
                                    build_id, created_by, applied_at)
        VALUES (?, 'LIVE', 'test', '1', 1, 'test', ?, now())
        """,
        run,
        curator);
    return run;
  }

  private @NotNull UUID grade(UUID run) {
    return step(run, UUID.randomUUID(), 0, "grade", null, "3", "1");
  }

  private @NotNull UUID step(
      UUID run,
      UUID item,
      int position,
      String path,
      @Nullable Integer index,
      String raw,
      String value) {
    UUID id = UUID.randomUUID();
    String kind =
        switch (path.split("\\[", 2)[0]) {
          case "cargoContainers" -> "RESOURCE_TYPE";
          case "tiers" -> "BLUEPRINT";
          default -> "ITEM";
        };
    jdbc.update(
        """
        INSERT INTO p4k_correction (id, created_at, updated_at, kind, record_guid, field_path,
                                    list_index, source, corrected_value, last_seen_raw_value,
                                    reason_de, reason_en, created_by, last_applied_run_id)
        VALUES (?, now(), now(), ?, ?, ?, ?, 'CURATOR', ?, ?, 'Grund.', 'Reason.', ?, ?)
        """,
        id,
        kind,
        item,
        path,
        index,
        value,
        raw,
        curator,
        run);
    jdbc.update(
        """
        INSERT INTO p4k_import_change (id, run_id, kind, guid, change_type, field_name,
                                       position, old_value, new_value)
        VALUES (gen_random_uuid(), ?, ?, ?, 'CORRECTED', ?, ?, ?, ?)
        """,
        run,
        kind,
        item,
        index == null ? path : path + "[" + index + "]",
        position,
        raw,
        value);
    return id;
  }

  private void edit(UUID correction, String fields, int hours) {
    jdbc.update(
        """
        INSERT INTO audit_event (id, occurred_at, domain, event_type, actor_handle, subject_id, details)
        SELECT gen_random_uuid(), r.applied_at + make_interval(hours => ?), 'CATALOGUE',
               'CATALOGUE_CORRECTION_CHANGED', 'test', c.id, ?
        FROM p4k_correction c JOIN p4k_import_run r ON r.id = c.last_applied_run_id
        WHERE c.id = ?
        """,
        hours,
        "changed=" + fields,
        correction);
  }
}
