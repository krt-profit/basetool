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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies that V552 clears a stored description that is nothing but a marker of the game files,
 * with its attestation, and leaves every other description as it is (REQ-P4K-121).
 */
@SpringBootTest
@Transactional
class V552ClearGameMarkerDescriptionsMigrationTest {

  private static final String SCRIPT = "db/migration/V552__clear_game_marker_descriptions.sql";

  private static final String UNTRANSLATED =
      "! GERMAN_(GERMANY) TRANSLATION NOT FOUND FOR LOCID: item_Descksar_smg_energy_01 !";

  private static final String MISSING = "<-=MISSING=->";

  private static final String REAL = "(PH) S42 Towel Rod\nAttachments: N/A";

  private static final String ORIGINS =
      """
      {"mass": {"origin": "UNENCRYPTED", "digest": "a"},
       "description_en": {"origin": "UNENCRYPTED", "digest": "b"},
       "description_de": {"origin": "UNENCRYPTED", "digest": "c"}}
      """;

  @Autowired private JdbcTemplate jdbc;

  @Test
  void clearsAnItemsMarkerWithItsAttestation_andKeepsItsOtherText() throws IOException {
    UUID untranslated = item(REAL, UNTRANSLATED);
    UUID real = item(REAL, REAL);

    runScript();

    assertThat(text("game_item", "description_en", untranslated)).isEqualTo(REAL);
    assertThat(text("game_item", "description_de", untranslated)).isNull();
    assertThat(attested("game_item", untranslated)).containsExactly("description_en", "mass");
    assertThat(text("game_item", "description_de", real)).isEqualTo(REAL);
    assertThat(attested("game_item", real))
        .containsExactly("description_de", "description_en", "mass");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "$%/3.0_N/A",
        " $%/4.1.2_N/A\n",
        "PLACEHOLDER",
        "PH",
        "TBD",
        "<= PLACEHOLDER =>",
        MISSING,
        UNTRANSLATED
      })
  void clearsEveryFormOfAMarker(@NotNull String marker) throws IOException {
    UUID marked = item(marker, marker);

    runScript();

    assertThat(text("game_item", "description_en", marked)).isNull();
    assertThat(text("game_item", "description_de", marked)).isNull();
    assertThat(attested("game_item", marked)).containsExactly("mass");
  }

  @ParameterizedTest
  @ValueSource(strings = {"PH - Navy Surplus Description", "tbd", "Placeholder", "N/A", REAL})
  void keepsATextThatIsNoMarker(@NotNull String description) throws IOException {
    UUID described = item(description, description);

    runScript();

    assertThat(text("game_item", "description_en", described)).isEqualTo(description);
    assertThat(text("game_item", "description_de", described)).isEqualTo(description);
  }

  @Test
  void clearsAShipTypesMarker() throws IOException {
    UUID ship = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_type (id, name, description_en, description_de, p4k_value_origins)"
            + " VALUES (?, ?, ?, ?, ?::jsonb)",
        ship,
        "V552 " + ship,
        MISSING,
        REAL,
        ORIGINS);

    runScript();

    assertThat(text("ship_type", "description_en", ship)).isNull();
    assertThat(text("ship_type", "description_de", ship)).isEqualTo(REAL);
    assertThat(attested("ship_type", ship)).containsExactly("description_de", "mass");
  }

  /**
   * Stores an item with attested descriptions.
   *
   * @param en its English description
   * @param de its German description
   * @return its id
   */
  @NotNull
  private UUID item(@NotNull String en, @NotNull String de) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO game_item (id, name, kind, source_systems, description_en, description_de,"
            + " p4k_value_origins) VALUES (?, ?, 'GENERIC', 'P4K', ?, ?, ?::jsonb)",
        id,
        "V552 " + id,
        en,
        de,
        ORIGINS);
    return id;
  }

  /**
   * Reads one text column of a row.
   *
   * @param table the table
   * @param column the column
   * @param id the row
   * @return its text, or {@code null}
   */
  @Nullable
  private String text(@NotNull String table, @NotNull String column, @NotNull UUID id) {
    return jdbc.queryForObject(
        "SELECT " + column + " FROM " + table + " WHERE id = ?", String.class, id);
  }

  /**
   * Lists the attested columns of a row by name.
   *
   * @param table the table
   * @param id the row
   * @return the column names in alphabetical order
   */
  @NotNull
  private List<String> attested(@NotNull String table, @NotNull UUID id) {
    return jdbc.queryForList(
        "SELECT jsonb_object_keys(p4k_value_origins) AS k FROM "
            + table
            + " WHERE id = ? ORDER BY k",
        String.class,
        id);
  }

  /**
   * Runs the migration script again on the migrated schema.
   *
   * @throws IOException when the script cannot be read
   */
  private void runScript() throws IOException {
    jdbc.execute(new ClassPathResource(SCRIPT).getContentAsString(StandardCharsets.UTF_8));
  }
}
