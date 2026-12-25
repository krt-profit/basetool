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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Export, deletion and merge of the reports about shared loadouts (REQ-LOADOUT-050). */
@SpringBootTest
@Transactional
class LoadoutReportPersonalDataTest {

  private static final String TEXT = "Geheimer Satz";

  @Autowired private LoadoutExportSections export;
  @Autowired private LoadoutUserErasure erasure;
  @Autowired private LoadoutUserReassignment reassignment;
  @Autowired private NamedParameterJdbcTemplate jdbc;
  @Autowired private ApplicationContext context;

  private ReportableShare share;
  private User reporter;

  @BeforeEach
  void seed() {
    share = ReportableShare.of(context);
    reporter = share.member("reporter");
    share.report(reporter, TEXT);
  }

  @Test
  void theExportOfAReportedMember_namesNeitherReporterNorText() {
    assertThat(exported("loadoutReportsAbout", share.owner()))
        .singleElement()
        .satisfies(row -> {
          assertThat(row).containsEntry("reported_name", "Escort").containsKey("reported_at");
          assertThat(row.toString())
              .doesNotContain(TEXT)
              .doesNotContain(reporter.getId().toString())
              .doesNotContain(reporter.getEffectiveName());
        });
    assertThat(exported("loadoutReportsMade", share.owner())).isEmpty();
  }

  @Test
  void theExportOfTheReporter_holdsTheirText_andNoOwner() {
    assertThat(exported("loadoutReportsMade", reporter))
        .singleElement()
        .satisfies(row -> {
          assertThat(row).containsEntry("report_text", TEXT);
          assertThat(row.toString()).doesNotContain(share.owner().getId().toString());
        });
  }

  @Test
  void deletingTheReporter_leavesTheOpenReportWithoutNameAndText() {
    erasure.erase(reporter.getId(), UUID.randomUUID());

    assertThat(rows())
        .singleElement()
        .satisfies(row ->
            assertThat(row)
                .containsEntry("reporter_id", null)
                .containsEntry("report_text", null)
                .containsEntry("owner_id", share.owner().getId()));
  }

  @Test
  void deletingTheReporter_deletesTheirClosedReports() {
    context
        .getBean(LoadoutShareModeration.class)
        .close(share.loadout(), new LoadoutReportsCloseRequest(LoadoutReportOutcome.CONFIRMED, 1));

    erasure.erase(reporter.getId(), UUID.randomUUID());

    assertThat(rows()).isEmpty();
  }

  @Test
  void deletingTheOwner_deletesTheReportsAboutThem() {
    erasure.erase(share.owner().getId(), UUID.randomUUID());

    assertThat(rows()).isEmpty();
  }

  @Test
  void mergingTwoReporters_countsThemAsOne() {
    User survivor = share.member("survivor");
    share.report(survivor, "Mine");

    reassignment.reassign(reporter.getId(), survivor.getId());

    assertThat(rows())
        .singleElement()
        .satisfies(row ->
            assertThat(row)
                .containsEntry("reporter_id", survivor.getId())
                .containsEntry("report_text", "Mine"));
  }

  @Test
  void mergingTheOwner_movesTheReportsAboutThem() {
    User survivor = share.member("survivor");

    reassignment.reassign(share.owner().getId(), survivor.getId());

    assertThat(rows())
        .singleElement()
        .satisfies(row -> assertThat(row).containsEntry("owner_id", survivor.getId()));
  }

  private List<Map<String, Object>> exported(String key, User member) {
    String sql =
        export.sections().stream()
            .filter(section -> section.key().equals(key))
            .findFirst()
            .orElseThrow()
            .sql();
    return jdbc.queryForList(sql, Map.of("userId", member.getId()));
  }

  private List<Map<String, Object>> rows() {
    return jdbc.queryForList(
        "SELECT * FROM loadout_share_report WHERE loadout_id = :id", Map.of("id", share.loadout()));
  }
}
