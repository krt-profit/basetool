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

import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.math.BigDecimal;
import java.sql.Connection;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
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

  @Test
  void aStoredRouteTakesItsExpectedFiguresOver() {
    for (String kind : new String[] {"saved", "shared", "unit", "mission"}) {
      jdbc.execute(
          "ALTER TABLE trade_route_"
              + kind
              + " DROP COLUMN cautious_profit, DROP COLUMN cautious_profit_per_hour");
    }
    UUID timed = store(new BigDecimal("120.50"));
    UUID untimed = store(null);

    Connection connection = DataSourceUtils.getConnection(dataSource);
    ScriptUtils.executeSqlScript(
        connection, new ClassPathResource("db/migration/V802__trade_route_cautious_profit.sql"));

    assertThat(figures(timed))
        .containsEntry("cautious_profit", new BigDecimal("990.00"))
        .containsEntry("cautious_profit_per_hour", new BigDecimal("120.50"));
    assertThat(figures(untimed))
        .containsEntry("cautious_profit", new BigDecimal("990.00"))
        .containsEntry("cautious_profit_per_hour", null);
  }

  private Map<String, Object> figures(UUID route) {
    return jdbc.queryForMap(
        "SELECT cautious_profit, cautious_profit_per_hour FROM trade_route_shared WHERE id = ?",
        route);
  }

  private UUID store(BigDecimal profitPerHour) {
    UUID id = UUID.randomUUID();
    UUID member = HangarFixtures.of(context).withTag("V802" + id).member("one").getId();
    jdbc.update(
        "INSERT INTO trade_route_shared (id, user_id, name, request, ships, route, data_version,"
            + " title, stop_count, ship_count, profit, profit_per_hour)"
            + " VALUES (?, ?, 'Run', '{}', '[]', '{}', 'v', 'A - B', 2, 1, 990.00, ?)",
        id,
        member,
        profitPerHour);
    return id;
  }
}
