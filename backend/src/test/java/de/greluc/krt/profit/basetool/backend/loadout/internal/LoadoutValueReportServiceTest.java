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

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE_GUN;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutReportProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutReportRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * What a report about a value keeps and when a value counts as disputed (REQ-LCALC-009 to -011).
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LoadoutValueReportServiceTest {

  @Autowired private LoadoutValueReportService service;
  @Autowired private LoadoutValueModeration moderation;
  @Autowired private LoadoutValueReportRepository reports;
  @Autowired private LoadoutCalculationService calculations;
  @Autowired private LoadoutProperties properties;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationContext context;
  @Autowired private ApplicationEvents events;

  private ValuedLoadout loadouts;
  private ValuedLoadout.Held first;

  @BeforeEach
  void seed() {
    loadouts = ValuedLoadout.of(context);
    first = loadouts.held("first");
  }

  @Test
  void aReport_keepsTheUnsavedSlots_andTheValueTheBackendComputed() {
    service.report(
        first.member().getId(),
        first.id(),
        new LoadoutValueReportRequest(
            LoadoutValueKind.ALPHA,
            60.0,
            " Zwei Waffen. ",
            List.of(entry(NOSE_GUN, loadouts.parts().otherGun)),
            List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP))));

    ValueReportDto report = open().getFirst();
    LoadoutCalculationDto computed =
        calculations.calculate(
            first.member().getId(),
            first.ship().getId(),
            new LoadoutCalculationRequest(
                List.of(entry(NOSE_GUN, loadouts.parts().otherGun)),
                List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP))));
    assertThat(report.calculated())
        .isEqualTo(LoadoutValueKind.ALPHA.of(computed.values()))
        .isNotEqualTo(ValuedLoadout.ALPHA);
    assertThat(report.shown()).isEqualTo(60.0);
    assertThat(report.text()).isEqualTo("Zwei Waffen.");
    assertThat(report.setup().parts())
        .extracting(ReportedPart::itemId)
        .contains(loadouts.parts().otherGun, loadouts.parts().shield);
    assertThat(report.setup().assignments())
        .containsExactly(Map.entry(NOSE, WeaponAssignment.OWN_GROUP));
    assertThat(jdbc.queryForMap("SELECT * FROM loadout_value_report WHERE id = ?", report.id()))
        .satisfies(row -> assertThat(row.toString()).doesNotContain("Escort"));
  }

  @Test
  void aValueTheCalculatorDoesNotState_isRefused_andSpendsNoReport() {
    LoadoutValueReportRequest missiles =
        new LoadoutValueReportRequest(LoadoutValueKind.MISSILES, 1.0, null, List.of(), List.of());

    for (int i = 0; i < properties.reportsPerHour(); i++) {
      assertThatThrownBy(() -> service.report(first.member().getId(), first.id(), missiles))
          .isInstanceOfSatisfying(
              LoadoutReportRefusedException.class,
              refusal ->
                  assertThat(refusal.getProblemCode())
                      .isEqualTo(LoadoutReportProblemCode.LOADOUT_VALUE_NOT_STATED));
    }
    loadouts.report(first, 30.0, null);
  }

  @Test
  void theHourlyNumber_countsBothKindsOfReports() {
    ReportableShare share = ReportableShare.of(context);
    share.report(first.member(), null);
    for (int i = 1; i < properties.reportsPerHour(); i++) {
      loadouts.report(first, 30.0, null);
    }

    assertThatThrownBy(() -> loadouts.report(first, 30.0, null))
        .isInstanceOf(RateLimitExceededException.class);
  }

  @Test
  void aLoadoutOfSomeoneElse_isRefusedLikeAnUnknownOne() {
    LoadoutValueReportRequest request =
        new LoadoutValueReportRequest(LoadoutValueKind.ALPHA, 1.0, null, List.of(), List.of());
    ValuedLoadout.Held second = loadouts.held("second");

    for (UUID id : List.of(second.id(), UUID.randomUUID())) {
      assertThatThrownBy(() -> service.report(first.member().getId(), id, request))
          .isInstanceOf(NotFoundException.class)
          .hasMessage(LoadoutService.LOADOUT_NOT_FOUND);
    }
  }

  @Test
  void threeMembersInOneDirection_disputeTheValue_andTellTheAdministratorsOnce() {
    loadouts.report(first, 30.0, null);
    loadouts.report(loadouts.held("second"), 25.0, null);
    assertThat(disputed()).isEmpty();

    loadouts.report(loadouts.held("third"), 40.0, null);
    loadouts.report(loadouts.held("fourth"), 40.0, null);

    assertThat(disputed()).containsExactly(LoadoutValueKind.ALPHA);
    assertThat(
            events.stream(NoticeEvent.class)
                .filter(
                    notice -> notice.eventType() == NotificationEventType.LOADOUT_VALUE_DISPUTED))
        .hasSize(1);
  }

  @Test
  void threeReportsOfOneMember_disputeNothing() {
    for (int i = 0; i < 3; i++) {
      loadouts.report(first, 30.0, null);
    }

    assertThat(disputed()).isEmpty();
  }

  @Test
  void twoAboveAndOneBelow_disputeNothing() {
    loadouts.report(first, 30.0, null);
    loadouts.report(loadouts.held("second"), 30.0, null);
    loadouts.report(loadouts.held("third"), 10.0, null);

    assertThat(disputed()).isEmpty();
  }

  @Test
  void threeWithinTwoPercent_disputeNothing() {
    loadouts.report(first, 24.4, null);
    loadouts.report(loadouts.held("second"), 24.4, null);
    loadouts.report(loadouts.held("third"), 24.4, null);

    assertThat(disputed()).isEmpty();
  }

  @Test
  void aCalculatedZero_isOffFromEveryOtherNumber() {
    assertThat(LoadoutDisputes.direction(0.0, 0.0)).isZero();
    assertThat(LoadoutDisputes.direction(0.0, 0.001)).isEqualTo(1);
    assertThat(LoadoutDisputes.direction(100.0, 102.0)).isZero();
    assertThat(LoadoutDisputes.direction(100.0, 97.9)).isEqualTo(-1);
  }

  @Test
  void theMark_goesWithAnotherBuild() {
    dispute();

    loadouts.parts().importBuild("4.5.0-live.2");

    assertThat(disputed()).isEmpty();
  }

  @Test
  void theMark_goesWithAnotherFormulaVersion() {
    dispute();

    jdbc.update(
        "UPDATE loadout_disputed_value SET formula_version = formula_version - 1"
            + " WHERE ship_type_id = ?",
        loadouts.type().getId());

    assertThat(disputed()).isEmpty();
  }

  @Test
  void theMark_showsOnItsShipTypeOnly() {
    ValuedLoadout.Held other = ValuedLoadout.of(context).held("other");
    dispute();

    LoadoutCalculationDto otherType = calculated(other);
    assertThat(LoadoutValueKind.ALPHA.of(otherType.values())).isEqualTo(ValuedLoadout.ALPHA);
    assertThat(otherType.disputed()).isEmpty();
  }

  @Test
  void reportingAValue_leavesNoAuditRow_evenWhenItSetsTheMark() {
    ValuedLoadout.Held second = loadouts.held("second");
    ValuedLoadout.Held third = loadouts.held("third");
    long before = audits();

    loadouts.report(first, 30.0, "Zwei Waffen.");
    loadouts.report(second, 30.0, null);
    loadouts.report(third, 30.0, null);

    assertThat(disputed()).containsExactly(LoadoutValueKind.ALPHA);
    assertThat(audits()).isEqualTo(before);
  }

  @Test
  void rejecting_takesTheMark_andTheRejectedReportsCountNoMore() {
    dispute();

    close(LoadoutReportOutcome.REJECTED, 3);
    assertThat(disputed()).isEmpty();
    loadouts.report(loadouts.held("fourth"), 30.0, null);

    assertThat(disputed()).isEmpty();
  }

  @Test
  void aConfirmedValue_staysDisputed_evenWithoutItsReports_andUnchanged() {
    dispute();

    close(LoadoutReportOutcome.CONFIRMED, 3);
    reports.deleteClosedBefore(Instant.now().plus(Duration.ofDays(1)));

    assertThat(disputed()).containsExactly(LoadoutValueKind.ALPHA);
    assertThat(LoadoutValueKind.ALPHA.of(calculated().values())).isEqualTo(ValuedLoadout.ALPHA);
  }

  @Test
  void closingAnotherNumberThanSeen_isRefused() {
    loadouts.report(first, 30.0, null);

    assertThatThrownBy(() -> close(LoadoutReportOutcome.REJECTED, 2))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  private void dispute() {
    loadouts.report(first, 30.0, null);
    loadouts.report(loadouts.held("second"), 30.0, null);
    loadouts.report(loadouts.held("third"), 30.0, null);
    assertThat(disputed()).containsExactly(LoadoutValueKind.ALPHA);
  }

  private void close(LoadoutReportOutcome outcome, int openReports) {
    moderation.close(new ValueReportsCloseRequest(loadouts.alpha(), outcome, openReports));
  }

  private List<ValueReportDto> open() {
    return moderation.reportsOf(loadouts.alpha(), PageRequest.of(0, 10)).getContent();
  }

  private Iterable<LoadoutValueKind> disputed() {
    return calculated().disputed();
  }

  private LoadoutCalculationDto calculated() {
    return calculated(first);
  }

  private LoadoutCalculationDto calculated(ValuedLoadout.Held held) {
    return calculations.calculate(
        held.member().getId(),
        held.ship().getId(),
        new LoadoutCalculationRequest(List.of(), List.of()));
  }

  private long audits() {
    reports.flush();
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT COUNT(*) FROM audit_event", Long.class));
  }
}
