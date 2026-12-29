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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.math.BigDecimal;
import java.sql.Connection;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.annotation.Transactional;

/** A route stored without a safety margin was planned at the expected prices (REQ-TRADE-200). */
@SpringBootTest
@Transactional
class V802CautiousProfitMigrationTest {

  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationContext context;

  @ParameterizedTest
  @EnumSource
  void aStoredRouteTakesItsExpectedFiguresOver(@NotNull Kind kind) {
    for (Kind any : Kind.values()) {
      jdbc.execute(
          "ALTER TABLE "
              + any.table
              + " DROP COLUMN cautious_profit, DROP COLUMN cautious_profit_per_hour");
    }
    UUID timed = store(kind, new BigDecimal("120.50"));
    UUID untimed = store(kind, null);

    Connection connection = DataSourceUtils.getConnection(dataSource);
    ScriptUtils.executeSqlScript(
        connection, new ClassPathResource("db/migration/V802__trade_route_cautious_profit.sql"));

    assertThat(figures(kind, timed))
        .containsEntry("cautious_profit", new BigDecimal("990.00"))
        .containsEntry("cautious_profit_per_hour", new BigDecimal("120.50"));
    assertThat(figures(kind, untimed))
        .containsEntry("cautious_profit", new BigDecimal("990.00"))
        .containsEntry("cautious_profit_per_hour", null);
    assertThat(mayBeNull(kind, "cautious_profit")).isEqualTo("NO");
    assertThat(mayBeNull(kind, "cautious_profit_per_hour")).isEqualTo("YES");
  }

  @NotNull
  private Map<String, Object> figures(@NotNull Kind kind, @NotNull UUID route) {
    return jdbc.queryForMap(
        "SELECT cautious_profit, cautious_profit_per_hour FROM " + kind.table + " WHERE id = ?",
        route);
  }

  private String mayBeNull(@NotNull Kind kind, @NotNull String column) {
    return jdbc.queryForObject(
        "SELECT is_nullable FROM information_schema.columns"
            + " WHERE table_schema = current_schema() AND table_name = ? AND column_name = ?",
        String.class,
        kind.table,
        column);
  }

  @NotNull
  private UUID store(@NotNull Kind kind, @Nullable BigDecimal profitPerHour) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO "
            + kind.table
            + " (id, "
            + kind.columns
            + ", name, request, ships, route, data_version, title, stop_count, ship_count,"
            + " profit, profit_per_hour) VALUES (?, "
            + kind.values
            + ", 'Run', '{}', '[]', '{}', 'v', 'A - B', 2, 1, 990.00, ?)",
        id,
        owner(kind),
        profitPerHour);
    return id;
  }

  @NotNull
  private UUID owner(@NotNull Kind kind) {
    return switch (kind) {
      case SAVED, SHARED ->
          HangarFixtures.of(context).withTag("V802" + UUID.randomUUID()).member("one").getId();
      case UNIT -> Squadron.IRIDIUM_ID;
      case MISSION -> {
        UUID mission = UUID.randomUUID();
        jdbc.update("INSERT INTO mission (id, name, version) VALUES (?, 'Op', 0)", mission);
        yield mission;
      }
    };
  }

  /**
   * The tables of stored routes, with the columns only they require; the owner is the one bound.
   */
  @RequiredArgsConstructor
  private enum Kind {
    SAVED("trade_route_saved", "user_id, last_opened_at, snapshot_at", "?, now(), now()"),
    SHARED("trade_route_shared", "user_id", "?"),
    UNIT("trade_route_unit", "owning_org_unit_id, snapshot_at", "?, now()"),
    MISSION(
        "trade_route_mission", "mission_id, snapshot_at, order_index, fleet", "?, now(), 0, '[]'");

    private final String table;
    private final String columns;
    private final String values;
  }
}
