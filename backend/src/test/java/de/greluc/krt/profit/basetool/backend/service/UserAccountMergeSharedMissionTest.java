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

package de.greluc.krt.profit.basetool.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.PayoutPreference;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.operation.internal.OperationPayoutDto;
import de.greluc.krt.profit.basetool.backend.operation.internal.OperationPayoutService;
import de.greluc.krt.profit.basetool.backend.platform.api.GlobalExceptionHandler;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.ProblemDetail;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.annotation.Transactional;

/**
 * Real-Postgres checks of an account merge whose two accounts meet in one mission or one operation
 * (REQ-SEC-046): the money, the crew place and the attendance reach the surviving participation,
 * the paid mark follows the member, and a settled operation both accounts share refuses the merge.
 */
@SpringBootTest
@Transactional
class UserAccountMergeSharedMissionTest {

  private static final Instant START = Instant.parse("2026-03-01T10:00:00Z");
  private static final Duration LENGTH = Duration.ofHours(2);
  private static final Instant END = START.plus(LENGTH);
  private static final Instant HALF = START.plus(LENGTH.dividedBy(2));

  private static final String SETTLED = "error.account_merge.settled_operation";
  private static final String ONE_CHOICE_DROPPED =
      " mission_participant.payout_preference=0 mission_participant.payout_preference.dropped=1";

  @Autowired private UserAccountMergeService mergeService;
  @Autowired private OperationPayoutService payoutService;
  @Autowired private GlobalExceptionHandler problems;
  @Autowired private UserRepository userRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  @MockitoBean private KeycloakService keycloakService;

  private final String tag = UUID.randomUUID().toString().substring(0, 8);
  private UUID source;
  private UUID target;
  private UUID comrade;
  private UUID admin;

  @BeforeEach
  void members() {
    source = member("shared-src-");
    target = member("shared-tgt-");
    comrade = member("shared-mate-");
    admin = member("shared-adm-");
  }

  @Test
  void everyFinanceEntryOfTheEmptiedParticipationReachesTheSurvivingOne() {
    UUID mission = mission(null);
    UUID emptied = participant(mission, source, START, END);
    UUID kept = participant(mission, target, START, END);
    UUID other = participant(mission, comrade, START, END);
    entry(mission, emptied, "EXPENSE", 1_200);
    entry(mission, emptied, "INCOME", 5_000);
    entry(mission, kept, "EXPENSE", 300);
    entry(mission, other, "INCOME", 700);
    Map<String, Object> before = missionSums(mission);

    merge();

    assertThat(missionSums(mission)).isEqualTo(before);
    assertThat(amountsOf(kept)).containsExactly("EXPENSE 300", "EXPENSE 1200", "INCOME 5000");
    assertThat(amountsOf(other)).containsExactly("INCOME 700");
    assertThat(participationsOf(mission)).containsExactlyInAnyOrder(target, comrade);
    assertThat(auditDetails())
        .contains(" mission_finance_entry.mission_participant_id=2")
        .contains(" mission_participant.user_id=0 mission_participant.user_id.dropped=1")
        .doesNotContain("payout_preference");
  }

  @Test
  void theCrewPlaceOnlyTheEmptiedParticipationHoldsMovesWithItsJobs() {
    UUID mission = mission(null);
    UUID emptied = participant(mission, source, START, END);
    UUID kept = participant(mission, target, START, END);
    UUID gunner = jobType("Gunner");
    UUID place = crewPlace(unit(mission), emptied, gunner);

    merge();

    assertThat(crewPlacesOf(kept)).containsExactly(place);
    assertThat(jobsOf(place)).containsExactly(gunner);
    assertThat(auditDetails())
        .contains(" mission_crew.mission_participant_id=1")
        .doesNotContain("mission_crew.mission_participant_id.dropped");
  }

  @Test
  void ofTwoCrewPlacesTheSurvivorKeepsItsOwn() {
    UUID mission = mission(null);
    UUID emptied = participant(mission, source, START, END);
    UUID kept = participant(mission, target, START, END);
    UUID pilot = jobType("Pilot");
    UUID dropped = crewPlace(unit(mission), emptied, jobType("Gunner"));
    UUID own = crewPlace(unit(mission), kept, pilot);

    merge();

    assertThat(crewPlacesOf(kept)).containsExactly(own);
    assertThat(jobsOf(own)).containsExactly(pilot);
    assertThat(jobsOf(dropped)).isEmpty();
    assertThat(auditDetails())
        .contains(
            " mission_crew.mission_participant_id=0"
                + " mission_crew.mission_participant_id.dropped=1");
  }

  @ParameterizedTest
  @CsvSource({"DONATE, PAYOUT", "PAYOUT, DONATE"})
  void anAttendanceTakenOverBringsThePayoutChoiceMadeForIt(String attended, String unattended) {
    UUID mission = mission(null);
    choose(participant(mission, source, START, HALF), attended);
    UUID kept = participant(mission, target, null, null);
    choose(kept, unattended);

    merge();

    assertThat(attendanceOf(kept)).containsExactly(START, HALF);
    assertThat(choiceOf(kept)).isEqualTo(attended);
    assertThat(auditDetails()).contains(" mission_participant.start_time=1");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("attendances")
  void twoAttendancesBecomeOne(
      String name, Window emptied, Window survivor, Window expected, String audited) {
    UUID mission = mission(null);
    choose(participant(mission, source, emptied.start(), emptied.end()), "DONATE");
    UUID kept = participant(mission, target, survivor.start(), survivor.end());

    merge();

    assertThat(attendanceOf(kept)).as(name).containsExactly(expected.start(), expected.end());
    assertThat(choiceOf(kept))
        .as("the choice of the survivor's own attendance")
        .isEqualTo("PAYOUT");
    assertThat(auditDetails()).contains(audited).contains(ONE_CHOICE_DROPPED);
  }

  static Stream<Arguments> attendances() {
    String joined = " mission_participant.start_time.joined=1";
    String survivorStays =
        " mission_participant.start_time=0 mission_participant.start_time.dropped=1";
    String emptiedWins =
        " mission_participant.start_time=1 mission_participant.start_time.dropped=1";
    return Stream.of(
        arguments("overlap", window(0, 60), window(30, 90), window(0, 90), joined),
        arguments("overlap the other way", window(30, 90), window(0, 60), window(0, 90), joined),
        arguments("touch", window(0, 60), window(60, 90), window(0, 90), joined),
        arguments("equal", window(0, 60), window(0, 60), window(0, 60), joined),
        arguments("contained", window(20, 40), window(0, 60), window(0, 60), joined),
        arguments(
            "gap, survivor longer", window(0, 20), window(30, 90), window(30, 90), survivorStays),
        arguments("gap, emptied longer", window(0, 60), window(70, 90), window(0, 60), emptiedWins),
        arguments("gap, same length", window(0, 20), window(30, 50), window(30, 50), survivorStays),
        arguments("open joins", window(0, null), window(30, 90), window(0, null), joined),
        arguments(
            "open after a gap wins",
            window(30, null),
            window(0, 20),
            window(30, null),
            emptiedWins),
        arguments(
            "open survivor after a gap",
            window(0, 20),
            window(30, null),
            window(30, null),
            survivorStays),
        arguments(
            "check-out cleared in the ended mission",
            window(110, null),
            window(0, 60),
            window(0, 60),
            survivorStays),
        arguments(
            "check-in after the end",
            window(130, null),
            window(0, 60),
            window(0, 60),
            survivorStays),
        arguments(
            "survivor's check-out cleared in the ended mission",
            window(0, 60),
            window(110, null),
            window(0, 60),
            emptiedWins),
        arguments(
            "check-out after the end",
            window(110, 400),
            window(0, 60),
            window(0, 60),
            survivorStays),
        arguments(
            "survivor's check-out after the end",
            window(0, 60),
            window(110, 400),
            window(0, 60),
            emptiedWins),
        arguments(
            "check-in before the start",
            window(-300, 10),
            window(60, 120),
            window(60, 120),
            survivorStays));
  }

  @Test
  void theMissionLeadMovesWithThePlannedJobAndTheComment() {
    UUID mission = mission(null);
    UUID lead = missionLeadJob();
    UUID emptied = participant(mission, source, START, END);
    plan(emptied, lead, true, "Leads from the bridge");
    UUID kept = participant(mission, target, START, END);

    merge();

    assertThat(planOf(kept))
        .containsEntry("job", lead)
        .containsEntry("lead", true)
        .containsEntry("comment", "Leads from the bridge");
    assertThat(auditDetails())
        .contains(" mission_participant.planned_task_job_type_id=1")
        .contains(" mission_participant.comment=1");
  }

  @Test
  void theSurvivorKeepsItsOwnPlannedJobAndComment() {
    UUID mission = mission(null);
    UUID pilot = jobType("Pilot");
    plan(participant(mission, source, START, END), missionLeadJob(), true, "Source");
    UUID kept = participant(mission, target, START, END);
    plan(kept, pilot, false, "Target");

    merge();

    assertThat(planOf(kept))
        .containsEntry("job", pilot)
        .containsEntry("lead", false)
        .containsEntry("comment", "Target");
    assertThat(auditDetails())
        .contains(" mission_participant.planned_task_job_type_id.dropped=1")
        .contains(" mission_participant.comment.dropped=1");
  }

  @Test
  void anOpenOperationReimbursesTheSurvivorForTheCostsOfBothAccounts() {
    UUID operation = operation();
    UUID mission = mission(operation);
    UUID emptied = participant(mission, source, START, END);
    UUID kept = participant(mission, target, START, END);
    UUID other = participant(mission, comrade, START, END);
    entry(mission, emptied, "EXPENSE", 1_200);
    entry(mission, kept, "EXPENSE", 300);
    entry(mission, other, "INCOME", 9_000);
    BigDecimal poolBefore = pool(payouts(operation));

    merge();

    List<OperationPayoutDto> after = payouts(operation);
    assertThat(pool(after)).isEqualByComparingTo(poolBefore);
    assertThat(rowOf(after, target).personalExpenses()).isEqualByComparingTo("1500");
    assertThat(after)
        .extracting(OperationPayoutDto::participantId)
        .containsExactlyInAnyOrder(target.toString(), comrade.toString());
  }

  @Test
  void thePaidMarkOfASettledOperationFollowsTheMember() {
    UUID operation = operation();
    UUID mission = mission(operation);
    participant(mission, source, START, END);
    participant(mission, comrade, START, END);
    mark(operation, source, true);
    jdbc.update(
        "UPDATE operation_payout_status SET updated_at = ? WHERE operation_id = ?",
        Timestamp.from(END),
        operation);
    List<OperationPayoutDto> before = payouts(operation);

    merge();

    List<OperationPayoutDto> after = payouts(operation);
    assertThat(rowOf(after, target).paidOut()).isTrue();
    assertThat(rowOf(after, target).payoutAmount())
        .isEqualByComparingTo(rowOf(before, source).payoutAmount());
    assertThat(marksOf(operation)).containsExactly(target.toString());
    assertThat(
            jdbc.queryForObject(
                "SELECT updated_at FROM operation_payout_status WHERE operation_id = ?",
                Timestamp.class,
                operation))
        .isAfter(Timestamp.from(END));
    assertThat(auditDetails()).contains(" operation_payout_status.participant_key=1");
  }

  @Test
  void ofTwoUnpaidMarksInAnOpenOperationOneRemains() {
    UUID operation = operation();
    UUID mission = mission(operation);
    participant(mission, source, START, END);
    participant(mission, target, START, END);
    mark(operation, source, false);
    mark(operation, target, false);

    merge();

    assertThat(marksOf(operation)).containsExactly(target.toString());
    assertThat(auditDetails())
        .contains(
            " operation_payout_status.participant_key=0"
                + " operation_payout_status.participant_key.dropped=1");
  }

  @Test
  void aSettledOperationWithBothAccountsInOneMissionRefusesTheMerge() {
    UUID operation = operation();
    UUID mission = mission(operation);
    UUID emptied = participant(mission, source, START, END);
    participant(mission, target, START, END);
    entry(mission, emptied, "EXPENSE", 1_200);
    mark(operation, comrade, true);

    assertRefused(SETTLED);

    assertThat(amountsOf(emptied)).containsExactly("EXPENSE 1200");
    assertThat(participationsOf(mission)).containsExactlyInAnyOrder(source, target);
  }

  @Test
  void aSettledOperationWithTheAccountsInTwoMissionsRefusesTheMerge() {
    UUID operation = operation();
    participant(mission(operation), source, START, END);
    participant(mission(operation), target, START, END);
    mark(operation, target, true);

    assertRefused(SETTLED);

    assertThat(marksOf(operation)).containsExactly(target.toString());
  }

  @Test
  void aSettledOperationRefusesTheMergeWhenItWouldRaiseAPayoutByRefiningCosts() {
    UUID operation = operation();
    UUID mission = mission(operation);
    participant(mission, target, START, END);
    refiningCosts(mission, source, 400);
    mark(operation, target, true);

    assertRefused(SETTLED);
  }

  @Test
  void withTheMarksWithdrawnTheMergeRunsAndThePayoutCanBeMarkedAgain() {
    UUID operation = operation();
    UUID mission = mission(operation);
    participant(mission, source, START, END);
    participant(mission, target, START, END);
    mark(operation, source, true);
    mark(operation, target, true);
    assertRefused(SETTLED);

    setPaid(operation, source, false);
    setPaid(operation, target, false);
    merge();
    setPaid(operation, target, true);

    assertThat(marksOf(operation)).containsExactly(target.toString());
    assertThat(rowOf(payouts(operation), target).paidOut()).isTrue();
  }

  @ParameterizedTest
  @CsvSource({"de, Beide Konten", "en, Both accounts"})
  void theRefusalNamesTheOperationInTheLanguageOfTheCaller(String language, String opening) {
    UUID operation = operation();
    participant(mission(operation), source, START, END);
    participant(mission(operation), target, START, END);
    mark(operation, target, true);

    assertThat(refusalIn(language)).startsWith(opening).contains(": Shared-Op-" + tag + ". ");
  }

  @ParameterizedTest(name = "{0}: {3} into {4}")
  @MethodSource("differentChoices")
  void inOneMissionOfAnOpenOperationTheSurvivorsChoiceCounts(
      String name, Window emptied, Window survivor, String given, String own) {
    UUID operation = operation();
    UUID mission = mission(operation);
    choose(participant(mission, source, emptied.start(), emptied.end()), given);
    choose(participant(mission, target, survivor.start(), survivor.end()), own);

    merge();

    assertThat(treatmentIn(operation)).as(name).isEqualTo(own);
    assertThat(auditDetails()).as(name).contains(ONE_CHOICE_DROPPED);
  }

  @ParameterizedTest
  @CsvSource({"DONATE, PAYOUT", "PAYOUT, DONATE"})
  void inTwoMissionsTheSurvivorsChoiceCountsForTheTimeOfBoth(String given, String own) {
    UUID operation = operation();
    UUID first = mission(operation);
    choose(participant(first, source, START, END), given);
    choose(participant(mission(operation), target, START, END), own);
    entry(first, participant(first, comrade, START, HALF), "INCOME", 9_000);

    merge();

    OperationPayoutDto row = rowOf(payouts(operation), target);
    assertThat(row.payoutPreference()).isEqualTo(PayoutPreference.valueOf(own));
    assertThat("DONATE".equals(own) ? row.donatedAmount() : row.shareAmount())
        .as("the share of four hours of five")
        .isEqualByComparingTo("7200");
    assertThat(auditDetails()).contains(ONE_CHOICE_DROPPED);
  }

  @ParameterizedTest
  @CsvSource({"DONATE, PAYOUT", "PAYOUT, DONATE"})
  void inAnOpenOperationAMereSignUpOfTheSurvivorKeepsItsChoice(String given, String own) {
    UUID operation = operation();
    UUID mission = mission(operation);
    choose(participant(mission, source, START, HALF), given);
    UUID kept = participant(mission, target, null, null);
    choose(kept, own);

    merge();

    assertThat(attendanceOf(kept)).containsExactly(START, HALF);
    assertThat(treatmentIn(operation)).isEqualTo(own);
    assertThat(auditDetails()).contains(ONE_CHOICE_DROPPED);
  }

  @Test
  void aSignUpOfTheSurvivorInAnotherMissionCountsAsTakingPart() {
    UUID operation = operation();
    choose(participant(mission(operation), source, START, END), "DONATE");
    participant(mission(operation), target, null, null);

    merge();

    assertThat(treatmentIn(operation)).isEqualTo("PAYOUT");
  }

  @Test
  void aDroppedDonationDoesNotComeBackWhenItsMissionEnds() {
    UUID operation = operation();
    UUID running = mission(operation);
    jdbc.update("UPDATE mission SET actual_end_time = NULL WHERE id = ?", running);
    choose(participant(running, source, START, null), "DONATE");
    participant(mission(operation), target, START, END);

    merge();
    jdbc.update(
        "UPDATE mission SET actual_end_time = ? WHERE id = ?", Timestamp.from(END), running);

    assertThat(treatmentIn(operation)).isEqualTo("PAYOUT");
  }

  @Test
  void aDonationOfTheSurvivorInAnotherMissionCountsForTheWholeOperation() {
    UUID operation = operation();
    UUID shared = mission(operation);
    choose(participant(shared, source, START, END), "DONATE");
    participant(shared, target, START, END);
    choose(participant(mission(operation), target, START, END), "DONATE");

    merge();

    assertThat(treatmentIn(operation)).isEqualTo("DONATE");
    assertThat(auditDetails()).doesNotContain("payout_preference");
  }

  @Test
  void ofTwoDonationsInOneOperationOneChoiceIsCountedAsDropped() {
    UUID operation = operation();
    choose(participant(mission(operation), source, START, END), "DONATE");
    choose(participant(mission(operation), source, START, END), "DONATE");
    participant(mission(operation), target, START, END);

    merge();

    assertThat(auditDetails()).contains(ONE_CHOICE_DROPPED);
  }

  @Test
  void aPayoutBesideADonationOfTheEmptiedAccountIsNoDifferentChoice() {
    UUID operation = operation();
    choose(participant(mission(operation), source, START, END), "DONATE");
    participant(mission(operation), source, START, END);
    choose(participant(mission(operation), target, START, END), "DONATE");

    merge();

    assertThat(treatmentIn(operation)).isEqualTo("DONATE");
    assertThat(auditDetails()).doesNotContain("payout_preference");
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aChoiceInAnOperationTheSurvivorTakesNoPartInStays(boolean settled) {
    UUID operation = operation();
    choose(participant(mission(operation), source, START, END), "DONATE");
    participant(mission(operation()), target, START, END);
    if (settled) {
      mark(operation, source, true);
    }

    merge();

    assertThat(treatmentIn(operation)).isEqualTo("DONATE");
    assertThat(auditDetails()).doesNotContain("payout_preference");
  }

  @Test
  void differentChoicesInASettledOperationRefuseTheMergeAndStay() {
    UUID operation = operation();
    UUID left = participant(mission(operation), source, START, END);
    choose(left, "DONATE");
    UUID kept = participant(mission(operation), target, START, END);
    mark(operation, target, true);

    assertRefused(SETTLED);

    assertThat(List.of(choiceOf(left), choiceOf(kept))).containsExactly("DONATE", "PAYOUT");
  }

  static Stream<Arguments> differentChoices() {
    return Stream.of(
            List.of("gap", window(0, 60), window(100, 120)),
            List.of("overlap", window(0, 90), window(80, 120)),
            List.of("touch", window(0, 60), window(60, 120)))
        .flatMap(shape ->
            Stream.of(
                arguments(shape.get(0), shape.get(1), shape.get(2), "DONATE", "PAYOUT"),
                arguments(shape.get(0), shape.get(1), shape.get(2), "PAYOUT", "DONATE")));
  }

  @Test
  void noChoiceCountsAsPayout() {
    UUID mission = mission(operation());
    choose(participant(mission, source, START, END), null);
    participant(mission, target, START, END);

    merge();

    assertThat(auditDetails()).doesNotContain("payout_preference");
  }

  @Test
  void anOpenCheckOutCountsOnlyUntilTheMissionEnded() {
    UUID operation = operation();
    UUID mission = mission(operation);
    participant(mission, source, minute(110), null);
    participant(mission, target, minute(0), minute(60));
    entry(mission, participant(mission, comrade, START, END), "INCOME", 9_000);

    merge();

    assertThat(rowOf(payouts(operation), target).payoutAmount()).isEqualByComparingTo("2985");
  }

  @Test
  void anOpenCheckOutInARunningMissionCountsUntilNow() {
    UUID mission = mission(null);
    jdbc.update("UPDATE mission SET actual_end_time = NULL WHERE id = ?", mission);
    participant(mission, source, minute(110), null);
    UUID kept = participant(mission, target, minute(0), minute(60));

    merge();

    assertThat(attendanceOf(kept)).containsExactly(minute(110), null);
  }

  @Test
  void aSettledOperationOnlyOneAccountTakesPartInDoesNotRefuseTheMerge() {
    UUID operation = operation();
    UUID shared = mission(null);
    participant(mission(operation), target, START, END);
    UUID emptied = participant(shared, source, START, END);
    UUID kept = participant(shared, target, START, END);
    entry(shared, emptied, "EXPENSE", 50);
    mark(operation, target, true);

    merge();

    assertThat(amountsOf(kept)).containsExactly("EXPENSE 50");
    assertThat(marksOf(operation)).containsExactly(target.toString());
  }

  private void merge() {
    entityManager.flush();
    mergeService.merge(source, target, admin);
    entityManager.flush();
    entityManager.clear();
  }

  private void assertRefused(String messageKey) {
    entityManager.flush();
    assertThatThrownBy(() -> mergeService.merge(source, target, admin))
        .isInstanceOf(BusinessConflictException.class)
        .hasMessage(messageKey);
  }

  /** The text a caller of the given language reads when the merge is refused. */
  private String refusalIn(String language) {
    entityManager.flush();
    BusinessConflictException refusal =
        catchThrowableOfType(
            BusinessConflictException.class, () -> mergeService.merge(source, target, admin));
    LocaleContextHolder.setLocale(Locale.of(language));
    try {
      ProblemDetail problem =
          problems.handleAppException(refusal, new MockHttpServletRequest()).getBody();
      assertThat(problem).isNotNull();
      return problem.getDetail();
    } finally {
      LocaleContextHolder.resetLocaleContext();
    }
  }

  private String auditDetails() {
    return jdbc.queryForObject(
        "SELECT details FROM audit_event WHERE event_type = 'USER_MERGED' AND target_user_id = ?",
        String.class,
        target);
  }

  private Map<String, Object> missionSums(UUID mission) {
    return jdbc.queryForMap(
        "SELECT count(*) AS entries,"
            + " coalesce(sum(amount) FILTER (WHERE type = 'INCOME'), 0) AS income,"
            + " coalesce(sum(amount) FILTER (WHERE type = 'EXPENSE'), 0) AS expense"
            + " FROM mission_finance_entry WHERE mission_id = ?",
        mission);
  }

  private List<String> amountsOf(UUID participant) {
    return jdbc.queryForList(
        "SELECT type || ' ' || trunc(amount) FROM mission_finance_entry"
            + " WHERE mission_participant_id = ? ORDER BY type, amount",
        String.class,
        participant);
  }

  private List<UUID> participationsOf(UUID mission) {
    return jdbc.queryForList(
        "SELECT user_id FROM mission_participant WHERE mission_id = ?", UUID.class, mission);
  }

  private List<Instant> attendanceOf(UUID participant) {
    return jdbc.queryForObject(
        "SELECT start_time, end_time FROM mission_participant WHERE id = ?",
        (row, _) ->
            Stream.of(row.getTimestamp("start_time"), row.getTimestamp("end_time"))
                .map(time -> time == null ? null : time.toInstant())
                .toList(),
        participant);
  }

  private String choiceOf(UUID participant) {
    return jdbc.queryForObject(
        "SELECT payout_preference FROM mission_participant WHERE id = ?",
        String.class,
        participant);
  }

  private void choose(UUID participant, String choice) {
    jdbc.update(
        "UPDATE mission_participant SET payout_preference = ? WHERE id = ?", choice, participant);
  }

  private Map<String, Object> planOf(UUID participant) {
    return jdbc.queryForMap(
        "SELECT planned_task_job_type_id AS job, is_mission_lead_participant AS lead, comment"
            + " FROM mission_participant WHERE id = ?",
        participant);
  }

  private void plan(UUID participant, UUID jobType, boolean lead, String comment) {
    jdbc.update(
        "UPDATE mission_participant SET planned_task_job_type_id = ?,"
            + " is_mission_lead_participant = ?, comment = ? WHERE id = ?",
        jobType,
        lead,
        comment,
        participant);
  }

  /** The one job type marked as mission lead; the schema allows a single one. */
  private UUID missionLeadJob() {
    jdbc.update("UPDATE job_type SET is_mission_lead = FALSE WHERE is_mission_lead");
    UUID id = jobType("Lead");
    jdbc.update("UPDATE job_type SET is_mission_lead = TRUE WHERE id = ?", id);
    return id;
  }

  private void setPaid(UUID operation, UUID user, boolean paid) {
    entityManager.clear();
    OperationPayoutService unproxied = AopTestUtils.getTargetObject(payoutService);
    unproxied.setPayoutStatusWithinTransaction(operation, user.toString(), paid);
    entityManager.flush();
  }

  /** An attendance; an absent end is an open one. */
  private record Window(Instant start, Instant end) {}

  private static Window window(int fromMinute, Integer toMinute) {
    return new Window(minute(fromMinute), toMinute == null ? null : minute(toMinute));
  }

  private static Instant minute(int afterStart) {
    return START.plus(Duration.ofMinutes(afterStart));
  }

  private List<UUID> crewPlacesOf(UUID participant) {
    return jdbc.queryForList(
        "SELECT id FROM mission_crew WHERE mission_participant_id = ?", UUID.class, participant);
  }

  private List<UUID> jobsOf(UUID crewPlace) {
    return jdbc.queryForList(
        "SELECT job_type_id FROM mission_crew_job_types WHERE mission_crew_id = ?",
        UUID.class,
        crewPlace);
  }

  private List<String> marksOf(UUID operation) {
    return jdbc.queryForList(
        "SELECT participant_key FROM operation_payout_status WHERE operation_id = ?",
        String.class,
        operation);
  }

  private List<OperationPayoutDto> payouts(UUID operation) {
    entityManager.flush();
    entityManager.clear();
    return payoutService.getOperationPayouts(operation);
  }

  /** How the payout treats the surviving member in the operation. */
  private String treatmentIn(UUID operation) {
    return rowOf(payouts(operation), target).payoutPreference().name();
  }

  private static OperationPayoutDto rowOf(List<OperationPayoutDto> payouts, UUID user) {
    return payouts.stream()
        .filter(row -> user.toString().equals(row.participantId()))
        .findFirst()
        .orElseThrow();
  }

  private static BigDecimal pool(List<OperationPayoutDto> payouts) {
    return payouts.stream()
        .map(OperationPayoutDto::personalExpenses)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private UUID member(String prefix) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(prefix + tag);
    user.setRank(1);
    user.setInKeycloak(false);
    return userRepository.saveAndFlush(user).getId();
  }

  private UUID operation() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO operation (id, name, status) VALUES (?, ?, 'COMPLETED')",
        id,
        "Shared-Op-" + tag);
    return id;
  }

  private UUID mission(UUID operation) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO mission (id, name, version, status, operation_id, actual_start_time,"
            + " actual_end_time) VALUES (?, ?, 0, 'COMPLETED', ?, ?, ?)",
        id,
        "Shared-Mission-" + tag,
        operation,
        Timestamp.from(START),
        Timestamp.from(END));
    return id;
  }

  private UUID participant(UUID mission, UUID user, Instant start, Instant end) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO mission_participant (id, version, mission_id, user_id, start_time, end_time,"
            + " payout_preference) VALUES (?, 0, ?, ?, ?, ?, 'PAYOUT')",
        id,
        mission,
        user,
        start == null ? null : Timestamp.from(start),
        end == null ? null : Timestamp.from(end));
    return id;
  }

  private void entry(UUID mission, UUID participant, String type, long amount) {
    jdbc.update(
        "INSERT INTO mission_finance_entry (id, version, created_at, updated_at, mission_id,"
            + " mission_participant_id, type, amount) VALUES (?, 0, now(), now(), ?, ?, ?, ?)",
        UUID.randomUUID(),
        mission,
        participant,
        type,
        amount);
  }

  private UUID unit(UUID mission) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO mission_unit (id, version, mission_id, name) VALUES (?, 0, ?, ?)",
        id,
        mission,
        "Unit " + tag);
    return id;
  }

  private UUID jobType(String name) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO job_type (id, version, name, archetype) VALUES (?, 0, ?, 'CREW')",
        id,
        name + "-" + tag);
    return id;
  }

  private UUID crewPlace(UUID unit, UUID participant, UUID jobType) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO mission_crew (id, version, mission_ship_id, mission_participant_id)"
            + " VALUES (?, 0, ?, ?)",
        id,
        unit,
        participant);
    jdbc.update(
        "INSERT INTO mission_crew_job_types (mission_crew_id, job_type_id) VALUES (?, ?)",
        id,
        jobType);
    return id;
  }

  private void refiningCosts(UUID mission, UUID owner, double expenses) {
    Location place = new Location();
    place.setName("Shared Hub " + tag);
    UUID location = locationRepository.saveAndFlush(TestPlaces.onOwnObject(place, jdbc)).getId();
    jdbc.update(
        "INSERT INTO refinery_order (id, version, created_at, updated_at, owner_id, location_id,"
            + " mission_id, expenses, last_changed_at)"
            + " VALUES (?, 0, now(), now(), ?, ?, ?, ?, now())",
        UUID.randomUUID(),
        owner,
        location,
        mission,
        expenses);
  }

  private void mark(UUID operation, UUID user, boolean paid) {
    jdbc.update(
        "INSERT INTO operation_payout_status (id, operation_id, participant_key, paid_out,"
            + " paid_out_at, settlement_fee_rate, settlement_calculated_at)"
            + " VALUES (?, ?, ?, ?, CASE WHEN ? THEN now() END, CASE WHEN ? THEN 0.005 END,"
            + " CASE WHEN ? THEN now() END)",
        UUID.randomUUID(),
        operation,
        user.toString(),
        paid,
        paid,
        paid,
        paid);
  }
}
