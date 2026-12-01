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
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Verifies the scope of imported names on an upgrade from the global-only schema. */
@Testcontainers
class V477BlueprintAliasScopeMigrationTest {
  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
          DockerImageName.parse(TestImages.POSTGRES).asCompatibleSubstituteFor("postgres"));

  @Test
  void onlyTheSystemSeedRemainsGlobalAndMembersKeepTheirOwnChoices() {
    var dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(dataSource).target("476").load().migrate();
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    UUID owner = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO app_user (id, username, version) VALUES (?, ?, 0)", owner, "Scope member");
    UUID memberChoice = alias(jdbc, "Member spelling", owner.toString());
    UUID seed = alias(jdbc, "Seed spelling", "system");
    UUID erased = alias(jdbc, "Unlinked spelling", null);
    UUID unknown = alias(jdbc, "Missing owner spelling", UUID.randomUUID().toString());

    Flyway.configure().dataSource(dataSource).target("477").load().migrate();

    assertThat(
            jdbc.queryForObject(
                "SELECT review_status FROM blueprint_external_alias WHERE id = ?",
                String.class,
                seed))
        .isEqualTo("GLOBAL");
    assertThat(
            jdbc.queryForObject(
                "SELECT submitted_by FROM blueprint_external_alias WHERE id = ?",
                UUID.class,
                memberChoice))
        .isNull();
    assertThat(
            jdbc.queryForObject(
                "SELECT created_by FROM blueprint_external_alias WHERE id = ?",
                String.class,
                memberChoice))
        .isEqualTo(owner.toString());
    assertThat(
            jdbc.queryForList(
                "SELECT id FROM blueprint_external_alias WHERE review_status = 'PENDING' AND id IN"
                    + " (?,?,?)",
                UUID.class,
                memberChoice,
                erased,
                unknown))
        .containsExactlyInAnyOrder(memberChoice, erased, unknown);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM blueprint_external_alias WHERE id IN (?, ?) AND created_by IS"
                    + " NULL",
                Integer.class,
                erased,
                unknown))
        .isEqualTo(2);
  }

  private static UUID alias(JdbcTemplate jdbc, String name, String author) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO blueprint_external_alias (id, external_name, source_system, product_key, product_name, created_by)
        VALUES (?, ?, 'SCMDB', 'product', 'Product', ?)
        """,
        id,
        name,
        author);
    return id;
  }
}
