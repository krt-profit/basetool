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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Export, erasure and merging of the reports a member made about values (REQ-LOADOUT-050). */
@SpringBootTest
@Transactional
class LoadoutValueReportPersonalDataTest {

  private static final String TEXT = "Geheimer Satz";

  @Autowired private LoadoutExportSections export;
  @Autowired private LoadoutUserErasure erasure;
  @Autowired private LoadoutUserReassignment reassignment;
  @Autowired private NamedParameterJdbcTemplate jdbc;
  @Autowired private ApplicationContext context;

  private ValuedLoadout loadouts;
  private User reporter;

  @BeforeEach
  void seed() {
    loadouts = ValuedLoadout.of(context);
    ValuedLoadout.Held held = loadouts.held("reporter");
    reporter = held.member();
    loadouts.report(held, 30.0, TEXT);
  }

  @Test
  void theExport_holdsTheReport_withItsSetup() {
    String sql =
        export.sections().stream()
            .filter(section -> section.key().equals("loadoutValueReports"))
            .findFirst()
            .orElseThrow()
            .sql();

    assertThat(jdbc.queryForList(sql, Map.of("userId", reporter.getId())))
        .singleElement()
        .satisfies(row ->
            assertThat(row)
                .containsEntry("report_text", TEXT)
                .containsEntry("value_kind", "ALPHA")
                .containsEntry("shown", 30.0)
                .containsKey("setup"));
  }

  @Test
  void deletingTheReporter_deletesTheReport() {
    erasure.erase(reporter.getId(), UUID.randomUUID());

    assertThat(reportsOf(reporter)).isZero();
  }

  @Test
  void mergingTheReporter_movesTheReport() {
    User survivor = loadouts.hangar().user("survivor");

    reassignment.reassign(reporter.getId(), survivor.getId());

    assertThat(reportsOf(reporter)).isZero();
    assertThat(reportsOf(survivor)).isEqualTo(1);
  }

  private long reportsOf(User member) {
    Long rows =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM loadout_value_report WHERE reporter_id = :id",
            Map.of("id", member.getId()),
            Long.class);
    return rows == null ? 0 : rows;
  }
}
