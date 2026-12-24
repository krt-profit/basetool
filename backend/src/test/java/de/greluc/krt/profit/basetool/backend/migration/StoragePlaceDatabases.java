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

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.RequiredArgsConstructor;
import org.flywaydb.core.Flyway;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Databases of one server at a version before a storage place and its starmap object share one id,
 * and the rows that give them storage places.
 */
@RequiredArgsConstructor
final class StoragePlaceDatabases {

  private static final AtomicInteger COUNT = new AtomicInteger();

  /** The server; its default database is the template of every database created here. */
  @NotNull private final PostgreSQLContainer server;

  /**
   * Migrates the template.
   *
   * @param version the version the databases start at
   */
  void migrateTheTemplate(@NotNull String version) {
    flyway(dataSource(server.getDatabaseName()), version).migrate();
  }

  /**
   * Creates a database from the template.
   *
   * @return the database
   */
  @NotNull
  SingleConnectionDataSource create() {
    String name = "places_" + COUNT.incrementAndGet();
    try (SingleConnectionDataSource maintenance = dataSource("postgres")) {
      new JdbcTemplate(maintenance)
          .execute("CREATE DATABASE %s TEMPLATE %s".formatted(name, server.getDatabaseName()));
    }
    return dataSource(name);
  }

  /**
   * Prepares the migration of a database.
   *
   * @param database the database
   * @param target the version to migrate to
   * @return the migration
   */
  @NotNull
  static Flyway flyway(@NotNull SingleConnectionDataSource database, @NotNull String target) {
    return Flyway.configure()
        .dataSource(database.getUrl(), database.getUsername(), database.getPassword())
        .target(target)
        .load();
  }

  /**
   * Inserts a starmap object with a random GUID.
   *
   * @param jdbc the database
   * @return its id
   */
  @NotNull
  static UUID object(@NotNull JdbcTemplate jdbc) {
    return insert(jdbc, "starmap_object", "p4k_uuid", UUID.randomUUID());
  }

  /**
   * Inserts a storage place.
   *
   * @param jdbc the database
   * @param city the city it references, or {@code null}
   * @param station the space station it references, or {@code null}
   * @param object its own starmap object, or {@code null}
   * @return its id
   */
  @NotNull
  static UUID place(
      @NotNull JdbcTemplate jdbc,
      @Nullable UUID city,
      @Nullable UUID station,
      @Nullable UUID object) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO location (id, name, city_id, space_station_id, starmap_object_id)"
            + " VALUES (?, ?, ?, ?, ?)",
        id,
        "Place " + id,
        city,
        station,
        object);
    return id;
  }

  /**
   * Inserts a row of a UEX table.
   *
   * @param jdbc the database
   * @param table the table
   * @param object the starmap object it links to, or {@code null}
   * @return its id
   */
  @NotNull
  static UUID uexRow(@NotNull JdbcTemplate jdbc, @NotNull String table, @Nullable UUID object) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO %s (id, name, starmap_object_id) VALUES (?, ?, ?)".formatted(table),
        id,
        "UEX " + id,
        object);
    return id;
  }

  /**
   * Inserts a row of which one column besides the id is given.
   *
   * @param jdbc the database
   * @param table the table
   * @param column the column
   * @param value its value
   * @return the row's id
   */
  @NotNull
  static UUID insert(
      @NotNull JdbcTemplate jdbc,
      @NotNull String table,
      @NotNull String column,
      @NotNull Object value) {
    UUID id = UUID.randomUUID();
    jdbc.update("INSERT INTO %s (id, %s) VALUES (?, ?)".formatted(table, column), id, value);
    return id;
  }

  @NotNull
  private SingleConnectionDataSource dataSource(@NotNull String database) {
    return new SingleConnectionDataSource(
        server.getJdbcUrl().replace("/" + server.getDatabaseName(), "/" + database),
        server.getUsername(),
        server.getPassword(),
        true);
  }
}
