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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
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
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The settlement of a P4K APPLY after its commit (REQ-P4K-081, REQ-HANGAR-036): the APPLY notes the
 * concept marks its GUIDs moved and commits; the follow-up moves them with their consequences,
 * reconciles the members' loaners, records the totals and counts itself; a failed follow-up leaves
 * the committed APPLY and its pending marks as they are, is counted, and the daily repair run's
 * settlement makes up for it. Every step commits on its own, as in production.
 */
@SpringBootTest
class P4kLoanerSettlementIntegrationTest {

  private static final String TAG = "Settle" + UUID.randomUUID().toString().substring(0, 8);

  private static final String BUILD = "4.4.0-LIVE.1";

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private P4kConceptMarks conceptMarks;
  @Autowired private P4kLoanerSettlement settlement;
  @Autowired private PendingConceptMarks pendingConceptMarks;
  @Autowired private P4kPendingConceptMarkRepository pendingRepository;
  @Autowired private P4kImportRunRepository runRepository;
  @Autowired private AuditRecorder auditRecorder;
  @Autowired private P4kApplyMetrics applyMetrics;
  @Autowired private MeterRegistry meterRegistry;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixApplications applications;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private ShipType hullD;
  private ShipType hullC;
  private User ada;

  @BeforeEach
  void setUp() {
    wipeMatrix();
    hullD = shipType("Hull D", false);
    hullC = shipType("Hull C", true);
    ada = user();
    ship(ada, hullD);
    LoanerMatrixFixture matrix =
        new LoanerMatrixFixture(parser, revisions, texts, mappings, applications, entityManager);
    inTransaction(() -> {
      matrix.keep(new String[][] {{"Hull D", "Hull C"}});
      matrix.mapShip("Hull D", hullD);
      matrix.mapLoaner("Hull C", hullC);
    });
  }

  @AfterEach
  void tearDown() {
    wipeMatrix();
  }

  @Test
  void theSettlementAfterTheApplysCommitMovesTheMarkAndEndsTheLoaners() {
    assertThat(loaners()).containsExactly(hullC.getId());
    UUID run = applyGivingHullDItsGuid();
    assertThat(loaners()).as("the APPLY itself reconciles nothing").containsExactly(hullC.getId());
    double settledBefore = settlements(CatalogueMetricNames.SETTLED_BY_APPLY, true);

    settlement.afterApply(run, BUILD);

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
    UUID run = applyGivingHullDItsGuid();
    P4kConceptMarks failingMarks = mock(P4kConceptMarks.class);
    when(failingMarks.settlePending()).thenThrow(new IllegalStateException("settlement failed"));
    P4kLoanerSettlement failing =
        new P4kLoanerSettlement(
            transactions,
            shipTypeRepository,
            failingMarks,
            pendingRepository,
            runRepository,
            auditRecorder,
            applyMetrics);
    double failedBefore = settlements(CatalogueMetricNames.SETTLED_BY_APPLY, false);
    double repairedBefore = settlements(CatalogueMetricNames.SETTLED_BY_REPAIR, true);

    failing.afterApply(run, BUILD);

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

  /**
   * Commits what an APPLY that gives Hull D a P4K GUID leaves: the GUID and the pending mark.
   *
   * @return the APPLY's run id
   */
  private UUID applyGivingHullDItsGuid() {
    UUID run = UUID.randomUUID();
    inTransaction(() -> {
      P4kConceptMarks.GuidHolders before = conceptMarks.holders();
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

  private User user() {
    User user = new User();
    user.setId(committed.user(UUID.randomUUID()));
    user.setUsername(TAG + "-ada-" + UUID.randomUUID());
    return userRepository.saveAndFlush(user);
  }

  private ShipType shipType(@NotNull String name, boolean withGuid) {
    ShipType type = new ShipType();
    type.setName(TAG + " " + name);
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    ShipType saved = shipTypeRepository.saveAndFlush(type);
    committed.shipType(saved.getId());
    return saved;
  }

  private void ship(@NotNull User owner, @NotNull ShipType type) {
    Ship ship = new Ship();
    ship.setName("Private name " + UUID.randomUUID());
    ship.setShipType(type);
    ship.setInsurance("LTI");
    ship.setOwner(owner);
    ship.setOrigin(ShipOrigin.PLEDGE);
    shipRepository.saveAndFlush(ship);
  }
}
