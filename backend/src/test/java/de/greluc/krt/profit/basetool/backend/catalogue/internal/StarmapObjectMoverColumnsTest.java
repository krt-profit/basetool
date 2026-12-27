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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A storage place that moves to another object takes every column the import writes along, leaves
 * what an administrator set, and no foreign key to a starmap object is forgotten (REQ-P4K-116).
 */
@SpringBootTest
class StarmapObjectMoverColumnsTest {

  /** The columns that belong to the row itself. */
  private static final List<String> ROW_COLUMNS = List.of("id", "version", "updated_at");

  /** The columns of other modules, which their reassignment participants move. */
  private static final List<String> COLUMNS_OF_OTHER_MODULES =
      List.of("trade_route_stop_rating.place_id");

  @Autowired private JdbcTemplate jdbc;

  @Test
  void everyColumnIsAssignedToTheGameTheAdminOrTheRow() {
    List<String> columns =
        jdbc.queryForList(
            "SELECT column_name FROM information_schema.columns"
                + " WHERE table_schema = current_schema() AND table_name = 'starmap_object'",
            String.class);

    assertThat(columns)
        .containsExactlyInAnyOrderElementsOf(
            Stream.of(
                    StarmapObjectMover.GAME_COLUMNS,
                    StarmapObjectMover.ADMIN_COLUMNS,
                    List.of(StarmapObjectMover.FIRST_LISTED_COLUMN),
                    ROW_COLUMNS)
                .flatMap(List::stream)
                .toList());
  }

  @Test
  void everyForeignKeyToAStarmapObjectFollows_exceptThePlacesOwnId() {
    List<String> foreignKeys =
        jdbc.queryForList(
            """
            SELECT c.conrelid::regclass || '.' || a.attname
            FROM pg_constraint c
            JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
            WHERE c.contype = 'f' AND c.confrelid = 'starmap_object'::regclass
              AND c.connamespace = current_schema()::regnamespace
            """,
            String.class);

    assertThat(foreignKeys)
        .containsExactlyInAnyOrderElementsOf(
            Stream.of(
                    StarmapObjectReference.all().stream()
                        .map(reference -> reference.table() + "." + reference.column()),
                    COLUMNS_OF_OTHER_MODULES.stream(),
                    Stream.of("location.id"))
                .flatMap(columns -> columns)
                .toList());
  }
}
