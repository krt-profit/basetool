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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Verifies that an upgrade gives every planet and moon of the approved list its surface type, skips
 * one the database does not hold, and that no other object can carry one (REQ-P4K-118).
 */
@Testcontainers
class V571StarmapSurfaceTypeMigrationTest {
  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
          DockerImageName.parse(TestImages.POSTGRES).asCompatibleSubstituteFor("postgres"));

  /** The approved list: P4K GUID, surface type and object type. */
  private static final String APPROVED =
      """
      551af60b-7727-4936-acc7-763d25d7a1de DESERT Planet
      f3fa9d13-3fdc-41f3-b5e5-25f0b74c0728 VOLCANIC Moon
      f8f07f5b-1c0e-47c9-aa50-46963065bf18 DESERT Moon
      6f22b292-38d6-4429-b504-99b39514a2f8 ROCK Moon
      11368ee6-a2de-4948-a9b0-608ce565f3e3 ROCK Moon
      c15033ab-2eb3-4d6d-b882-0cb336e67ed8 GAS Planet
      b41a1bc9-5bca-489b-8273-de90f18ec60d VOLCANIC Moon
      e658b2b1-fae7-4945-89b8-b332f235d59b DESERT Moon
      ee63a520-43df-4e1c-8af7-8b8df06b3dd2 ICE Moon
      35a9f8f5-8f80-4796-83db-7d7362baeb9a CITY Planet
      452de0e6-e31d-4e2c-b249-1c4244cb713b ICE Moon
      d6f1ccd9-fbfb-4086-9608-8466ef2c1c93 ROCK Moon
      5a529db7-1a4e-45b0-bdcb-a5a0c7a7fc57 ICE Planet
      3304263b-f133-41f8-85e7-79693e5bb2de ICE Moon
      2a21d86f-ebf0-4052-a134-c414c9998592 ICE Moon
      732dedf3-9530-4972-98ab-2fcae64669db ICE Moon
      bd473b11-e20d-415f-bac3-e9e8099582b2 ROCK Planet
      ee842006-2374-4fe9-939d-8f02ac8cd4f3 DESERT Planet
      59637d5a-c67a-47eb-96dc-b648298f0023 TEMPERATE Planet
      ac826dfb-7142-4a15-bcdd-8e15d337ad1f ROCK Planet
      c8cd0adb-d75e-483e-aa5c-027495c83cdc GAS Planet
      88c11b95-0d17-4d48-ad6f-2bbaad4a472f VOLCANIC Moon
      baccdeb5-1960-487e-beab-d7b51f1871d1 ROCK Moon
      d8935d2e-1b10-4b50-b188-80e35dd0876a DESERT Moon
      73733370-d920-4056-9326-8c1f8b5a8a04 ICE Moon
      5a680a01-11c3-40f9-a200-42832cf8707a VOLCANIC Moon
      b5240b3a-ee0e-4c3f-b93c-f7aaadc81b2e VOLCANIC Moon
      8c462714-a82e-4d91-8d13-33b325a8efa5 ICE Planet
      2a8a3554-b2f2-489d-a50c-5adff46cbf1b ROCK Planet
      """;

  private record Body(UUID guid, String surfaceType, String type) {}

  @Test
  void theApprovedBodiesGetTheirType_andNoOtherObjectCanHaveOne() {
    var dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(dataSource).target("570").load().migrate();
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    List<Body> approved = APPROVED.lines().map(V571StarmapSurfaceTypeMigrationTest::body).toList();
    List<Body> held = approved.subList(1, approved.size());
    held.forEach(body -> insert(jdbc, body.guid(), body.type()));
    UUID unlisted = UUID.randomUUID();
    insert(jdbc, unlisted, "Planet");
    UUID station = UUID.randomUUID();
    insert(jdbc, station, "Manmade");
    UUID untyped = UUID.randomUUID();
    insert(jdbc, untyped, null);

    Flyway.configure().dataSource(dataSource).target("571").load().migrate();

    Map<UUID, String> stored =
        jdbc
            .queryForList(
                "SELECT p4k_uuid, surface_type FROM starmap_object WHERE surface_type IS NOT NULL")
            .stream()
            .collect(
                Collectors.toMap(
                    row -> (UUID) row.get("p4k_uuid"), row -> (String) row.get("surface_type")));
    assertThat(approved).hasSize(29);
    assertThat(stored)
        .containsExactlyInAnyOrderEntriesOf(
            held.stream().collect(Collectors.toMap(Body::guid, Body::surfaceType)));
    for (UUID other : List.of(station, untyped)) {
      assertThatThrownBy(() -> paint(jdbc, other, "ROCK"))
          .isInstanceOf(DataIntegrityViolationException.class)
          .hasMessageContaining("ck_starmap_object_surface_body");
    }
    assertThatThrownBy(() -> paint(jdbc, unlisted, "CHEESE"))
        .hasMessageContaining("ck_starmap_object_surface_type");
    paint(jdbc, unlisted, "TEMPERATE");
  }

  private static Body body(String line) {
    String[] parts = line.split(" ", -1);
    return new Body(UUID.fromString(parts[0]), parts[1], parts[2]);
  }

  private static void insert(JdbcTemplate jdbc, UUID guid, String type) {
    jdbc.update(
        "INSERT INTO starmap_object (id, p4k_uuid, type) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        guid,
        type);
  }

  private static void paint(JdbcTemplate jdbc, UUID guid, String surfaceType) {
    jdbc.update("UPDATE starmap_object SET surface_type = ? WHERE p4k_uuid = ?", surfaceType, guid);
  }
}
