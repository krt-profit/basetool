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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static de.greluc.krt.profit.basetool.backend.support.HangarFixtures.ownedBy;
import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.persistedSquadron;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PendingConceptMarks;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixApplications;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixParser;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixRevisions;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextMappings;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The settlement of a P4K APPLY after its commit (REQ-P4K-081, REQ-HANGAR-036): the APPLY notes the
 * concept marks its GUIDs moved and commits; the follow-up moves them with their consequences,
 * reconciles the members' loaners, records the totals and counts itself; a failed follow-up leaves
 * the committed APPLY and its pending marks as they are, is counted, and the daily repair run's
 * settlement makes up for it. The unit overviews hear of the concept ships whose grants changed
 * since the grants read before the APPLY, and of none when the APPLY changed none (REQ-HANGAR-013).
 * Every step commits on its own, as in production.
 */
@SpringBootTest
class P4kLoanerSettlementIntegrationTest {

  private static final String TAG = "Settle" + UUID.randomUUID().toString().substring(0, 8);

  private static final String BUILD = "4.4.0-LIVE.1";

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private ApplicationContext context;
  @Autowired private P4kConceptMarks conceptMarks;
  @Autowired private P4kLoanerSettlement settlement;
  @Autowired private PendingConceptMarks pendingConceptMarks;
  @Autowired private P4kPendingConceptMarkRepository pendingRepository;
  @Autowired private MeterRegistry meterRegistry;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixApplications applications;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  @MockitoSpyBean private LiveSyncPublisher publisher;

  private HangarFixtures seed;
  private ShipType hullD;
  private ShipType hullC;
  private User ada;
  private User erin;
  private OrgUnit erinsUnit;

  @BeforeEach
  void setUp() {
    wipeMatrix();
    seed = HangarFixtures.of(context).withTag(TAG).withCommitted(committed);
    hullD = seed.shipType("Hull D", false);
    hullC = seed.shipType("Hull C", true);
    ada = seed.user("ada");
    seed.ship(ada, hullD);
    erinsUnit = squadron();
    erin = seed.user("erin");
    seed.ship(erin, hullD, ownedBy(erinsUnit));
    LoanerMatrixFixture matrix =
        new LoanerMatrixFixture(parser, revisions, texts, mappings, applications, entityManager);
    inTransaction(() ->
        matrix.apply(
            new String[][] {{"Hull D", "Hull C"}},
            Map.of("Hull D", List.of(hullD), "Hull C", List.of(hullC))));
  }

  @AfterEach
  void tearDown() {
    wipeMatrix();
  }

  @Test
  void theSettlementAfterTheApplysCommitMovesTheMarkAndEndsTheLoaners() {
    assertThat(loaners()).containsExactly(hullC.getId());
    LoanerCatalogueSnapshot before = settlement.beforeApply();
    UUID run = applyGivingHullDItsGuid();
    assertThat(loaners()).as("the APPLY itself reconciles nothing").containsExactly(hullC.getId());
    double settledBefore = settlements(CatalogueMetricNames.SETTLED_BY_APPLY, true);

    settlement.afterApply(run, BUILD, before);

    assertThat(status(hullD)).isEqualTo(ShipTypeStatus.FLIGHT_READY);
    assertThat(loaners()).isEmpty();
    assertThat(pendingTypes()).doesNotContain(hullD.getId());
    assertThat(settledEvent(run))
        .containsEntry("subject_label", BUILD)
        .satisfies(event ->
            assertThat(event.get("details")).asString().startsWith("settledBy=APPLY marks=1 "));
    assertThat(markEventDetails(hullD)).startsWith("cause=P4K from=CONCEPT_SHIP to=FLIGHT_READY");
    assertThat(settlements(CatalogueMetricNames.SETTLED_BY_APPLY, true))
        .isEqualTo(settledBefore + 1);
  }

  @Test
  void aFailedSettlementLeavesTheCommittedApplyIntact_isCounted_andTheRepairSettlesIt() {
    LoanerCatalogueSnapshot before = settlement.beforeApply();
    UUID run = applyGivingHullDItsGuid();
    P4kLoanerSettlement failing = P4kLoanerSettlementFixtures.failing(context);
    double failedBefore = settlements(CatalogueMetricNames.SETTLED_BY_APPLY, false);
    double repairedBefore = settlements(CatalogueMetricNames.SETTLED_BY_REPAIR, true);

    failing.afterApply(run, BUILD, before);

    assertThat(settlements(CatalogueMetricNames.SETTLED_BY_APPLY, false))
        .isEqualTo(failedBefore + 1);
    assertThat(guidOf(hullD)).as("the committed APPLY stays").isNotNull();
    assertThat(pendingTypes()).contains(hullD.getId());
    assertThat(loaners()).containsExactly(hullC.getId());

    assertThat(pendingConceptMarks.settlePending()).isTrue();

    assertThat(status(hullD)).isEqualTo(ShipTypeStatus.FLIGHT_READY);
    assertThat(loaners()).isEmpty();
    assertThat(pendingTypes()).doesNotContain(hullD.getId());
    assertThat(settledEvent(run))
        .satisfies(event ->
            assertThat(event.get("details")).asString().startsWith("settledBy=REPAIR marks=1 "));
    assertThat(settlements(CatalogueMetricNames.SETTLED_BY_REPAIR, true))
        .isEqualTo(repairedBefore + 1);
    assertThat(pendingConceptMarks.settlePending()).as("nothing left to settle").isFalse();
  }

  @Test
  void aSettlementAfterAnApplyThatChangedNoGrantRefreshesNoUnitOverview() {
    OrgUnit unit = erinsHullDInAUnitWithHerLoanerOutsideIt();
    assertThat(pendingTypes()).as("no earlier APPLY's marks wait").isEmpty();
    LoanerCatalogueSnapshot before = settlement.beforeApply();
    clearInvocations(publisher);

    settlement.afterApply(UUID.randomUUID(), BUILD, before);

    assertThat(unitOverviewRooms())
        .as("the APPLY left every concept ship's grants as they were")
        .doesNotContain(room(unit));
  }

  @Test
  void aSettlementAfterAnApplyThatChangedNothingShownRefreshesNeitherTheMatrixNorTheLoanerColumn() {
    assertThat(pendingTypes()).as("no earlier APPLY's marks wait").isEmpty();
    LoanerCatalogueSnapshot before = settlement.beforeApply();
    clearInvocations(publisher);

    settlement.afterApply(UUID.randomUUID(), BUILD, before);

    assertThat(loanerPageSections())
        .as("the APPLY changed no grant, no ship type's name, GUID or retirement")
        .isEmpty();
  }

  @Test
  void aSettlementAfterAnApplyThatRenamedAShipTypeRefreshesTheMatrixAndTheLoanerColumn() {
    LoanerCatalogueSnapshot before = settlement.beforeApply();
    jdbc.update("UPDATE ship_type SET name = ? WHERE id = ?", TAG + " Hull C MkII", hullC.getId());
    clearInvocations(publisher);

    settlement.afterApply(UUID.randomUUID(), BUILD, before);

    assertThat(loanerPageSections())
        .as("the matrix's pairs tab and the ship-data loaner column name the Hull C")
        .contains("loaner-pairs", "loaners");
  }

  @Test
  void aSettlementAfterAnApplyThatRetiredAGrantedLoanerRefreshesTheUnitsOfItsConceptShips() {
    OrgUnit unit = erinsHullDInAUnitWithHerLoanerOutsideIt();
    LoanerCatalogueSnapshot before = settlement.beforeApply();
    jdbc.update("UPDATE ship_type SET p4k_deleted_at = now() WHERE id = ?", hullC.getId());
    clearInvocations(publisher);

    settlement.afterApply(UUID.randomUUID(), BUILD, before);

    assertThat(unitOverviewRooms())
        .as("Erin's Hull D grants the Hull C no longer; her ended loaner was in no unit")
        .contains(room(unit));
  }

  @Test
  void aSettlementThatFindsAnEarlierApplysMarksPendingRefreshesTheUnitOfEveryConceptShip() {
    OrgUnit unit = erinsHullDInAUnitWithHerLoanerOutsideIt();
    LoanerCatalogueSnapshot before = settlement.beforeApply();
    inTransaction(() ->
        assertThat(
                pendingRepository.note(
                    hullC.getId(), true, false, UUID.randomUUID(), Instant.now()))
            .isEqualTo(1));
    clearInvocations(publisher);

    settlement.afterApply(UUID.randomUUID(), BUILD, before);

    assertThat(unitOverviewRooms())
        .as("the grants before this APPLY do not cover the earlier one's changes")
        .contains(room(unit));
    assertThat(pendingTypes()).doesNotContain(hullC.getId());
  }

  /**
   * Moves the Hull C loaner the applied revision granted Erin through the Hull D in her unit out of
   * that unit, so only the unit overview's grant observer names the unit.
   *
   * @return the unit of Erin's Hull D
   */
  private OrgUnit erinsHullDInAUnitWithHerLoanerOutsideIt() {
    assertThat(
            jdbc.update(
                "UPDATE ship SET owning_org_unit_id = NULL WHERE owner_id = ? AND origin ="
                    + " 'LOANER'",
                erin.getId()))
        .as("Erin holds the Hull C loaner")
        .isEqualTo(1);
    return erinsUnit;
  }

  /**
   * Commits what an APPLY that gives Hull D a P4K GUID leaves: the GUID and the pending mark.
   *
   * @return the APPLY's run id
   */
  private UUID applyGivingHullDItsGuid() {
    UUID run = UUID.randomUUID();
    inTransaction(() -> {
      P4kConceptMarks.MarkHolders before = conceptMarks.holders();
      jdbc.update(
          "UPDATE ship_type SET p4k_uuid = ? WHERE id = ?", UUID.randomUUID(), hullD.getId());
      assertThat(conceptMarks.notePending(before, run, Instant.now())).isEqualTo(1);
    });
    return run;
  }

  /**
   * Reads one series of the settlement counter.
   *
   * @param source the settlement's source
   * @param succeeded whether it committed
   * @return the count
   */
  private double settlements(@NotNull String source, boolean succeeded) {
    return meterRegistry
        .get(CatalogueMetricNames.P4K_LOANER_SETTLEMENTS)
        .tag(CatalogueMetricNames.TAG_SOURCE, source)
        .tag(
            MetricNames.TAG_OUTCOME,
            succeeded ? MetricNames.OUTCOME_SUCCEEDED : MetricNames.OUTCOME_FAILED)
        .counter()
        .count();
  }

  private Map<String, Object> settledEvent(@NotNull UUID run) {
    return jdbc.queryForMap(
        "SELECT subject_label, details FROM audit_event"
            + " WHERE event_type = 'CATALOGUE_P4K_LOANERS_SETTLED' AND subject_id = ?"
            + " ORDER BY occurred_at DESC LIMIT 1",
        run);
  }

  private String markEventDetails(@NotNull ShipType type) {
    return jdbc.queryForObject(
        "SELECT details FROM audit_event"
            + " WHERE event_type = 'CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED'"
            + " AND subject_id = ? ORDER BY occurred_at DESC LIMIT 1",
        String.class,
        type.getId());
  }

  private List<UUID> loaners() {
    return jdbc.queryForList(
        "SELECT ship_type_id FROM ship WHERE owner_id = ? AND origin = 'LOANER'",
        UUID.class,
        ada.getId());
  }

  private List<UUID> pendingTypes() {
    return jdbc.queryForList("SELECT ship_type_id FROM p4k_concept_mark_pending", UUID.class);
  }

  private UUID guidOf(@NotNull ShipType type) {
    return jdbc.queryForObject(
        "SELECT p4k_uuid FROM ship_type WHERE id = ?", UUID.class, type.getId());
  }

  private ShipTypeStatus status(@NotNull ShipType type) {
    return Objects.requireNonNull(
        transactions.execute(
            _ -> ConceptShips.typeStatus(shipTypeRepository.findById(type.getId()).orElseThrow())));
  }

  /**
   * Runs a step in a transaction of its own that commits.
   *
   * @param step the step
   */
  private void inTransaction(@NotNull Runnable step) {
    transactions.executeWithoutResult(_ -> step.run());
  }

  /**
   * Removes every kept revision, text and RSI report row, which the matrix tests own between them;
   * keeping a revision reports its rows to the RSI sync report.
   */
  private void wipeMatrix() {
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    jdbc.update("DELETE FROM external_sync_report WHERE source_system = 'RSI'");
  }

  /**
   * Reads the canonical unit-overview rooms the publisher was handed, in order and with repeats.
   *
   * @return the rooms of the classes {@code hangar-unit} and {@code hangar-units}
   */
  private List<String> unitOverviewRooms() {
    ArgumentCaptor<LiveSyncTopic> topics = ArgumentCaptor.forClass(LiveSyncTopic.class);
    verify(publisher, atLeast(0)).publishAfterCommit(topics.capture(), any());
    return topics.getAllValues().stream()
        .filter(topic ->
            topic.topicClass() == LiveSyncTopicClass.HANGAR_UNIT
                || topic.topicClass() == LiveSyncTopicClass.HANGAR_UNITS)
        .map(LiveSyncTopic::canonical)
        .toList();
  }

  /**
   * Reads the sections the publisher was handed for the loaner matrix pages ({@code
   * catalogue-admin}) and the column „Loaner" of {@code /ship-data} ({@code loaners} in the global
   * catalogue room).
   *
   * @return the loaner sections, in order and with repeats
   */
  private List<String> loanerPageSections() {
    ArgumentCaptor<LiveSyncTopic> topics = ArgumentCaptor.forClass(LiveSyncTopic.class);
    ArgumentCaptor<List<String>> sections = ArgumentCaptor.captor();
    verify(publisher, atLeast(0)).publishAfterCommit(topics.capture(), sections.capture());
    List<String> loanerSections = new ArrayList<>();
    for (int frame = 0; frame < topics.getAllValues().size(); frame++) {
      LiveSyncTopicClass topicClass = topics.getAllValues().get(frame).topicClass();
      if (topicClass == LiveSyncTopicClass.CATALOGUE_ADMIN
          || topicClass == LiveSyncTopicClass.CATALOGUE) {
        sections.getAllValues().get(frame).stream()
            .filter(section -> section.startsWith("loaner"))
            .forEach(loanerSections::add);
      }
    }
    return loanerSections;
  }

  private static String room(@NotNull OrgUnit unit) {
    return LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_UNIT, unit.getId()).canonical();
  }

  private OrgUnit squadron() {
    Squadron squadron = persistedSquadron(squadronRepository, TAG + "-E", null);
    committed.orgUnit(squadron.getId());
    return squadron;
  }
}
