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

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Holds {@code V462__drop_ship_production_status.sql} to its effect: a ship carries no production
 * status of its own, and the pledge columns the import writes stay (REQ-HANGAR-015).
 */
@SpringBootTest
class V462DropShipProductionStatusMigrationTest {

  @Autowired private JdbcTemplate jdbc;

  @Test
  void theShipNoLongerCarriesAProductionStatus() {
    List<String> columns =
        jdbc.queryForList(
            "SELECT column_name FROM information_schema.columns"
                + " WHERE table_schema = current_schema() AND table_name = 'ship'",
            String.class);

    assertThat(columns)
        .contains("pledge_id", "pledge_date", "pledge_cost", "origin_locked")
        .doesNotContain("production_status");
  }

  @Test
  void theStatusCheckIsGone() {
    List<String> constraints =
        jdbc.queryForList(
            "SELECT constraint_name FROM information_schema.table_constraints"
                + " WHERE table_schema = current_schema() AND table_name = 'ship'"
                + " AND constraint_type = 'CHECK'",
            String.class);

    assertThat(constraints)
        .contains("ck_ship_pledge_cost_non_negative", "ck_ship_origin")
        .doesNotContain("ck_ship_production_status");
  }
}
