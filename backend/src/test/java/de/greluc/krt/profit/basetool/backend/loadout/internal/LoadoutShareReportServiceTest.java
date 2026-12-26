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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutReportProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutReportRefusedException;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/** What a report about a share stores, whom it tells and when it is refused (REQ-LOADOUT-041). */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LoadoutShareReportServiceTest {

  @Autowired private LoadoutShareReportService service;
  @Autowired private LoadoutShareModeration moderation;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutProperties properties;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationContext context;
  @Autowired private ApplicationEvents events;
  @MockitoSpyBean private LiveSyncPublisher publisher;

  private ReportableShare share;
  private User reporter;

  @BeforeEach
  void seed() {
    share = ReportableShare.of(context);
    reporter = share.member("reporter");
  }

  @Test
  void aReport_keepsTheNameOfThatMoment_besideTodays() {
    share.report(reporter, "  Beleidigend.\nBitte ansehen.  ");
    verify(publisher)
        .publishAfterCommit(
            LiveSyncTopic.global(LiveSyncTopicClass.LOADOUT_ADMIN), List.of("reports"));
    loadouts.changeLabel(
        share.owner().getId(), share.loadout(), new LoadoutLabelRequest("Harmless", null, 0L));

    ReportedShareDto row = row();

    assertThat(row.reportedName()).isEqualTo("Escort");
    assertThat(row.currentName()).isEqualTo("Harmless");
    assertThat(row.text()).isEqualTo("Beleidigend.\nBitte ansehen.");
    assertThat(row.owner()).isEqualTo(ReportMemberDto.of(share.owner()));
    assertThat(row.reporter()).isEqualTo(ReportMemberDto.of(reporter));
    assertThat(row.openReports()).isEqualTo(1);
    assertThat(row.shared()).isTrue();
  }

  @Test
  void aSecondReportOfTheSameMember_isRefusedWhileTheFirstIsOpen() {
    share.report(reporter, null);

    assertThatThrownBy(() -> share.report(reporter, "Again"))
        .isInstanceOfSatisfying(
            LoadoutReportRefusedException.class,
            refusal ->
                assertThat(refusal.getProblemCode())
                    .isEqualTo(LoadoutReportProblemCode.LOADOUT_SHARE_ALREADY_REPORTED));

    moderation.close(
        share.loadout(), new LoadoutReportsCloseRequest(LoadoutReportOutcome.REJECTED, 1));
    share.report(reporter, "Again");
    assertThat(row().text()).isEqualTo("Again");
  }

  @Test
  void aRepeatedReport_spendsNoReport() {
    share.report(reporter, null);

    for (int i = 0; i < properties.reportsPerHour(); i++) {
      assertThatThrownBy(() -> share.report(reporter, null))
          .isInstanceOf(LoadoutReportRefusedException.class);
    }

    ReportableShare.of(context).report(reporter, null);
  }

  @Test
  void onlyTheFirstOpenReport_tellsTheAdministrators_withoutNamesOrText() {
    share.report(reporter, "Geheimer Satz");
    share.report(share.member("second"), null);

    assertThat(notices()).hasSize(1);
    assertThat(notices().getFirst().toString())
        .doesNotContain("Escort")
        .doesNotContain("Geheimer Satz")
        .doesNotContain(share.code())
        .doesNotContain(reporter.getId().toString());

    moderation.close(
        share.loadout(), new LoadoutReportsCloseRequest(LoadoutReportOutcome.CONFIRMED, 2));
    share.report(share.member("third"), null);
    assertThat(notices()).hasSize(2);
  }

  @Test
  void theFirstReport_standsForTheOthers_andTheirNumberIsGiven() {
    share.report(reporter, "First");
    share.report(share.member("second"), "Second");

    assertThat(row().text()).isEqualTo("First");
    assertThat(row().openReports()).isEqualTo(2);
  }

  @Test
  void makingAReport_leavesNoAuditRow() {
    long before = audits();

    share.report(reporter, "Text");

    assertThat(audits()).isEqualTo(before);
  }

  @Test
  void aTextOutOfItsBounds_isRefused() {
    for (String text : List.of("x".repeat(501), "a\u0000b", "a\u202Eb")) {
      assertThatThrownBy(() -> share.report(reporter, text))
          .isInstanceOfSatisfying(
              LoadoutReportRefusedException.class,
              refusal ->
                  assertThat(refusal.getProblemCode())
                      .isEqualTo(LoadoutReportProblemCode.LOADOUT_REPORT_TEXT_NOT_ALLOWED));
    }
    share.report(reporter, "x".repeat(500));
  }

  @Test
  void aCodeThatOpensNothing_isNotFound_andSpendsNoReport() {
    for (int i = 0; i < properties.reportsPerHour(); i++) {
      LoadoutShareReportRequest unknown = new LoadoutShareReportRequest("nonsense", null);
      assertThatThrownBy(() -> service.report(reporter.getId(), unknown))
          .isInstanceOf(NotFoundException.class);
    }

    share.report(reporter, null);
    assertThat(row().openReports()).isEqualTo(1);
  }

  @Test
  void theReportAfterTheHourlyNumber_isRefused_forThisMemberOnly() {
    List<ReportableShare> others =
        Stream.generate(() -> ReportableShare.of(context))
            .limit(properties.reportsPerHour())
            .toList();
    others.forEach(other -> other.report(reporter, null));

    assertThatThrownBy(() -> share.report(reporter, null))
        .isInstanceOf(RateLimitExceededException.class);
    share.report(share.member("second"), null);
  }

  private ReportedShareDto row() {
    return moderation.list(PageRequest.of(0, 100)).stream()
        .filter(row -> row.loadoutId().equals(share.loadout()))
        .findFirst()
        .orElseThrow();
  }

  private List<NoticeEvent> notices() {
    return events.stream(NoticeEvent.class)
        .filter(notice -> notice.eventType() == NotificationEventType.LOADOUT_SHARE_REPORTED)
        .toList();
  }

  private long audits() {
    Long rows = jdbc.queryForObject("SELECT COUNT(*) FROM audit_event", Long.class);
    return rows == null ? 0 : rows;
  }
}
