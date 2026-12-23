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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies that V651 parses a ship type's comma-separated container sizes into a list as the UEX
 * sync does, a value with any non-numeric entry becoming unknown (REQ-TRADE-018). The script runs
 * again on the text column it replaced; the test rolls back.
 */
@SpringBootTest
@Transactional
class V651ShipTypeContainerSizesMigrationTest {

  private static final String SCRIPT = "db/migration/V651__ship_type_container_sizes_list.sql";

  @Autowired private JdbcTemplate jdbc;
  @Autowired private ShipTypeRepository shipTypes;

  @Test
  void everyStoredTextBecomesItsList() throws IOException {
    jdbc.execute(
        """
        ALTER TABLE ship_type DROP COLUMN container_sizes, ADD COLUMN container_sizes VARCHAR(64)
        """);
    Map<UUID, List<Integer>> expected = new LinkedHashMap<>();
    expected.put(shipType("1"), List.of(1));
    expected.put(shipType("32,1,24"), List.of(32, 1, 24));
    expected.put(shipType(" 1 , 2,4 "), List.of(1, 2, 4));
    for (String unknown : new String[] {null, "", "  ", "1,two", "1,,2", "1,", "1.5", "n/a"}) {
      expected.put(shipType(unknown), null);
    }

    jdbc.execute(new ClassPathResource(SCRIPT).getContentAsString(StandardCharsets.UTF_8));

    expected.forEach((id, sizes) ->
        assertThat(shipTypes.findById(id).orElseThrow().getContainerSizes())
            .as("ship type %s", id)
            .isEqualTo(sizes));
  }

  /**
   * Inserts a ship type with a stored text of container sizes.
   *
   * @param sizes the text
   * @return the ship type's id
   */
  private UUID shipType(@Nullable String sizes) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_type (id, name, container_sizes) VALUES (?, ?, ?)",
        id,
        "V651 '" + sizes + "' " + id,
        sizes);
    return id;
  }
}
