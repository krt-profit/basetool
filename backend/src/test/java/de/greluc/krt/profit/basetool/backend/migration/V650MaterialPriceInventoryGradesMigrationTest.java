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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies that V650 turns the two status Booleans of a price row into inventory grades: {@code
 * true} was grade 1, {@code false} and an absent value stay unknown (REQ-TRADE-003). The script
 * runs again on the Boolean columns it replaced; each test rolls back.
 */
@SpringBootTest
@Transactional
class V650MaterialPriceInventoryGradesMigrationTest {

  private static final String SCRIPT = "db/migration/V650__material_price_inventory_grades.sql";

  private static final String BOOLEAN_COLUMNS =
      """
      ALTER TABLE material_price
          DROP COLUMN inventory_grade_buy,
          DROP COLUMN inventory_grade_sell,
          ADD COLUMN status_buy BOOLEAN,
          ADD COLUMN status_sell BOOLEAN
      """;

  @Autowired private JdbcTemplate jdbc;

  @Test
  void everyOldStatusPairBecomesItsGrades() throws IOException {
    Boolean[] states = {true, false, null};
    jdbc.execute(BOOLEAN_COLUMNS);
    UUID material = material();
    UUID[][] rows = new UUID[states.length][states.length];
    for (int buy = 0; buy < states.length; buy++) {
      for (int sell = 0; sell < states.length; sell++) {
        rows[buy][sell] = priceRow(material);
        jdbc.update(
            "UPDATE material_price SET status_buy = ?, status_sell = ? WHERE id = ?",
            states[buy],
            states[sell],
            rows[buy][sell]);
      }
    }

    jdbc.execute(new ClassPathResource(SCRIPT).getContentAsString(StandardCharsets.UTF_8));

    for (int buy = 0; buy < states.length; buy++) {
      for (int sell = 0; sell < states.length; sell++) {
        Map<String, Object> grades =
            jdbc.queryForMap(
                "SELECT inventory_grade_buy, inventory_grade_sell FROM material_price WHERE id = ?",
                rows[buy][sell]);
        assertThat(grades)
            .as("status_buy=%s, status_sell=%s", states[buy], states[sell])
            .containsEntry("inventory_grade_buy", grade(states[buy]))
            .containsEntry("inventory_grade_sell", grade(states[sell]));
      }
    }
  }

  @Test
  void aGradeOutsideTheScaleIsRefused() {
    UUID row = priceRow(material());

    assertThatThrownBy(() ->
            jdbc.update("UPDATE material_price SET inventory_grade_buy = 8 WHERE id = ?", row))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_material_price_inventory_grade_buy");
  }

  /**
   * The grade an old status becomes.
   *
   * @param status the old value
   * @return 1 for {@code true}, otherwise {@code null}
   */
  private static @Nullable Integer grade(@Nullable Boolean status) {
    return Boolean.TRUE.equals(status) ? 1 : null;
  }

  /**
   * Inserts a material.
   *
   * @return its id
   */
  private @NotNull UUID material() {
    UUID material = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type) VALUES (?, ?, 'RAW', 'SCU')",
        material,
        "V650 " + material);
    return material;
  }

  /**
   * Inserts a price row without values at a terminal of its own.
   *
   * @param material the priced material
   * @return the row's id
   */
  private @NotNull UUID priceRow(@NotNull UUID material) {
    UUID terminal = UUID.randomUUID();
    UUID row = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO terminal (id, name, hidden) VALUES (?, ?, FALSE)",
        terminal,
        "V650 " + terminal);
    jdbc.update(
        "INSERT INTO material_price (id, material_id, terminal_id) VALUES (?, ?, ?)",
        row,
        material,
        terminal);
    return row;
  }
}
