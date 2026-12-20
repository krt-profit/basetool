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
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;

/**
 * Verifies that V525 turns each manual P4K override of a material into a curator's correction of
 * its commodity record, authored by the override's latest audit actor or the review case's
 * resolver, skips an override no correction can express, and drops both flags (REQ-P4K-024,
 * REQ-P4K-025). The flags are added back and the script runs again inside a rolled-back transaction
 * on the migrated schema.
 */
@SpringBootTest
class V525MaterialP4kOverrideCorrectionsMigrationTest {

  private static final String SCRIPT =
      "db/migration/V525__move_material_p4k_overrides_into_corrections.sql";

  @Autowired private DataSource dataSource;

  @Test
  void movesEachExpressibleOverrideIntoOneCuratorCorrection_andDropsTheFlags() throws Exception {
    try (Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      try (var sql = connection.createStatement()) {
        sql.execute(
            "ALTER TABLE material ADD COLUMN resource_group_manual BOOLEAN NOT NULL DEFAULT FALSE,"
                + " ADD COLUMN refined_material_manual BOOLEAN NOT NULL DEFAULT FALSE");
      }
      UUID earlierActor = user(connection);
      UUID latestActor = user(connection);
      UUID resolver = user(connection);
      UUID metal = UUID.randomUUID();
      UUID resourceGroup = category(connection, metal);
      UUID adminCategory = category(connection, null);
      UUID targetSubtype = UUID.randomUUID();
      UUID target = material(connection, null, targetSubtype, null, null);

      UUID audited = UUID.randomUUID();
      UUID auditedRow = material(connection, audited, null, resourceGroup, null);
      overrideGroup(connection, auditedRow);
      overrideSet(connection, auditedRow, earlierActor, "2026-01-01T00:00:00Z");
      overrideSet(connection, auditedRow, latestActor, "2026-02-01T00:00:00Z");
      UUID reviewed = UUID.randomUUID();
      UUID reviewedRow = material(connection, reviewed, null, resourceGroup, null);
      overrideGroup(connection, reviewedRow);
      assigned(connection, reviewedRow, resolver);
      UUID refined = UUID.randomUUID();
      UUID refinedRow = material(connection, refined, null, null, target);
      update(
          connection,
          "UPDATE material SET refined_material_manual = TRUE WHERE id = ?",
          refinedRow);
      overrideSet(connection, refinedRow, latestActor, "2026-03-01T00:00:00Z");
      UUID admin = UUID.randomUUID();
      UUID adminRow = material(connection, admin, null, adminCategory, null);
      overrideGroup(connection, adminRow);
      overrideSet(connection, adminRow, latestActor, "2026-03-01T00:00:00Z");
      UUID authorless = UUID.randomUUID();
      overrideGroup(connection, material(connection, authorless, null, resourceGroup, null));

      try (var sql = connection.createStatement()) {
        sql.execute(
            new String(
                new ClassPathResource(SCRIPT).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8));
      }

      String metalValue = '"' + metal.toString() + '"';
      assertThat(corrections(connection, audited))
          .containsExactly("typeGuid|" + metalValue + "|" + latestActor);
      assertThat(corrections(connection, reviewed))
          .containsExactly("typeGuid|" + metalValue + "|" + resolver);
      assertThat(corrections(connection, refined))
          .containsExactly("refinedSubtypeGuid|\"" + targetSubtype + "\"|" + latestActor);
      assertThat(corrections(connection, admin)).isEmpty();
      assertThat(corrections(connection, authorless)).isEmpty();
      try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT count(*) FROM information_schema.columns WHERE table_name = 'material'"
                      + " AND column_name IN ('resource_group_manual', 'refined_material_manual')");
          ResultSet rows = statement.executeQuery()) {
        rows.next();
        assertThat(rows.getLong(1)).isZero();
      }
      connection.rollback();
    }
  }

  /**
   * Stores a user an audit event or a review case can name.
   *
   * @param connection the connection of the rolled-back transaction
   * @return the user's id
   * @throws SQLException if the insert fails
   */
  private static @NotNull UUID user(@NotNull Connection connection) throws SQLException {
    UUID id = UUID.randomUUID();
    update(
        connection,
        "INSERT INTO app_user (id, username, version) VALUES (?, ?, 0)",
        id,
        "v525-" + id);
    return id;
  }

  /**
   * Stores a material category.
   *
   * @param connection the connection of the rolled-back transaction
   * @param p4kUuid its resource group GUID, {@code null} for an admin category
   * @return its id
   * @throws SQLException if the insert fails
   */
  private static @NotNull UUID category(@NotNull Connection connection, @Nullable UUID p4kUuid)
      throws SQLException {
    UUID id = UUID.randomUUID();
    update(
        connection,
        "INSERT INTO material_category (id, name, version, p4k_uuid) VALUES (?, ?, 0, ?)",
        id,
        "V525 " + id,
        p4kUuid);
    return id;
  }

  /**
   * Stores a material.
   *
   * @param connection the connection of the rolled-back transaction
   * @param p4kUuid its commodity record GUID
   * @param subtypeGuid its P4K subtype GUID
   * @param categoryId its category
   * @param refinedId the material it refines into
   * @return its id
   * @throws SQLException if the insert fails
   */
  private static @NotNull UUID material(
      @NotNull Connection connection,
      @Nullable UUID p4kUuid,
      @Nullable UUID subtypeGuid,
      @Nullable UUID categoryId,
      @Nullable UUID refinedId)
      throws SQLException {
    UUID id = UUID.randomUUID();
    update(
        connection,
        "INSERT INTO material (id, name, type, quantity_type, is_manual_raw_material, is_job_order,"
            + " is_visible, source_systems, p4k_uuid, p4k_subtype_uuid, category_id,"
            + " refined_material_id) VALUES (?, ?, 'RAW', 'SCU', false, false, true, 'UEX_ONLY',"
            + " ?, ?, ?, ?)",
        id,
        "V525 " + id,
        p4kUuid,
        subtypeGuid,
        categoryId,
        refinedId);
    return id;
  }

  /**
   * Marks a material's resource group as manually overridden.
   *
   * @param connection the connection of the rolled-back transaction
   * @param materialId the material
   * @throws SQLException if the update fails
   */
  private static void overrideGroup(@NotNull Connection connection, @NotNull UUID materialId)
      throws SQLException {
    update(connection, "UPDATE material SET resource_group_manual = TRUE WHERE id = ?", materialId);
  }

  /**
   * Stores the audit event an admin's override of a material wrote.
   *
   * @param connection the connection of the rolled-back transaction
   * @param materialId the material
   * @param actor the admin
   * @param occurredAt when it happened, as an ISO instant
   * @throws SQLException if the insert fails
   */
  private static void overrideSet(
      @NotNull Connection connection,
      @NotNull UUID materialId,
      @NotNull UUID actor,
      @NotNull String occurredAt)
      throws SQLException {
    update(
        connection,
        "INSERT INTO audit_event (id, occurred_at, domain, event_type, actor_user_id, actor_handle,"
            + " subject_id) VALUES (?, ?::timestamptz, 'CATALOGUE',"
            + " 'CATALOGUE_MATERIAL_P4K_OVERRIDE_SET', ?, 'admin', ?)",
        UUID.randomUUID(),
        occurredAt,
        actor,
        materialId);
  }

  /**
   * Stores a "no resource group" case an admin resolved by assigning a group to the material.
   *
   * @param connection the connection of the rolled-back transaction
   * @param materialId the material
   * @param resolver the admin
   * @throws SQLException if an insert fails
   */
  private static void assigned(
      @NotNull Connection connection, @NotNull UUID materialId, @NotNull UUID resolver)
      throws SQLException {
    UUID run = UUID.randomUUID();
    update(
        connection,
        "INSERT INTO p4k_import_run (id, channel, build_branch, build_version, change_number,"
            + " build_id, created_by, applied_at) VALUES (?, 'LIVE', 'sc-alpha-4.10', '4.10.3', 1,"
            + " 'v525-build', ?, now())",
        run,
        resolver);
    update(
        connection,
        "INSERT INTO p4k_review_case (id, kind, guid, reason, status, row_id, first_run_id,"
            + " last_run_id, resolution, resolved_by, resolved_at) VALUES (?, 'COMMODITY', ?,"
            + " 'NO_RESOURCE_GROUP', 'REVIEWED', ?, ?, ?, 'ASSIGN', ?, now())",
        UUID.randomUUID(),
        UUID.randomUUID(),
        materialId,
        run,
        run,
        resolver);
  }

  /**
   * Lists the live curator corrections of a commodity record.
   *
   * @param connection the connection the script ran on
   * @param recordGuid the commodity record
   * @return each as {@code fieldPath|correctedValue|createdBy}
   * @throws SQLException if the query fails
   */
  private static @NotNull List<String> corrections(
      @NotNull Connection connection, @NotNull UUID recordGuid) throws SQLException {
    List<String> found = new ArrayList<>();
    try (PreparedStatement statement =
        connection.prepareStatement(
            "SELECT field_path, corrected_value, created_by FROM p4k_correction"
                + " WHERE kind = 'COMMODITY' AND record_guid = ? AND source = 'CURATOR'"
                + " AND lifted_at IS NULL AND reason_de IS NOT NULL AND reason_en IS NOT NULL")) {
      statement.setObject(1, recordGuid);
      try (ResultSet rows = statement.executeQuery()) {
        while (rows.next()) {
          found.add(rows.getString(1) + "|" + rows.getString(2) + "|" + rows.getString(3));
        }
      }
    }
    return found;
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
      @NotNull Connection connection, @NotNull String sql, @Nullable Object... parameters)
      throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      for (int i = 0; i < parameters.length; i++) {
        statement.setObject(i + 1, parameters[i]);
      }
      statement.executeUpdate();
    }
  }
}
