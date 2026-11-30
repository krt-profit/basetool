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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import java.util.concurrent.Future;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The lock order of a P4K write of ship-type GUIDs (REQ-HANGAR-036, ADR-0421): a review resolution
 * takes the loaner-grants lock before its first ship-type write, as every catalogue trigger does,
 * while an APPLY takes none, so a member's hangar write runs beside a running APPLY, a concept-ship
 * override waits only for a ship-type row the APPLY wrote, never in a cycle, and the settlement
 * after the APPLY's commit takes the lock like any catalogue trigger.
 */
@SpringBootTest
class P4kConceptMarksLockOrderIntegrationTest {

  private static final String TAG = "LockOrder" + UUID.randomUUID().toString().substring(0, 8);

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private P4kConceptMarks conceptMarks;
  @Autowired private P4kImportService importService;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kLoanerSettlement settlement;
  @Autowired private ShipTypeConceptOverrideService overrides;
  @Autowired private ShipCommands shipCommands;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private MeterRegistry meterRegistry;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private JdbcTemplate jdbc;

  private TransactionTemplate transactions;
  private LockRace race;

  @BeforeEach
  void setUp() {
    transactions = new TransactionTemplate(transactionManager);
    race = new LockRace(transactions, jdbc);
  }

  @AfterEach
  void tearDown() {
    race.close();
  }

  @Test
  void anOverrideWaitsForTheLoanerGrantsLockFromTheStartOfAReviewWrite() throws Exception {
    LockRace.Held<P4kConceptMarks.GuidHolders> reviewWrite = race.hold(null, conceptMarks::before);

    Future<Integer> override =
        race.startWaiting(null, () -> transactions.execute(_ -> shipTypes.lockLoanerGrants()));

    reviewWrite.commit();
    LockRace.finish(override);
  }

  @Test
  void aMembersHangarWriteRunsBesideARunningApply() throws Exception {
    LockRace.Held<P4kImportResultDto> apply =
        race.holdRolledBack(
            null,
            () ->
                new P4kImportRuns(importService, jobRepository)
                    .apply(P4kTestCatalogues.fixtureBytes(), false));

    LockRace.finish(
        race.start(
            null,
            () -> {
              transactions.executeWithoutResult(_ -> shipCommands.lockLoaners(UUID.randomUUID()));
              return null;
            }));

    apply.commit();
  }

  @Test
  void anOverrideDuringARunningApplyWaitsForTheShipTypeRowAlone_andEndsWithTheApplysCommit()
      throws Exception {
    ShipType type = shipType();
    LockRace.Held<Integer> apply =
        race.hold(
            null,
            () -> {
              conceptMarks.holders();
              return jdbc.update(
                  "UPDATE ship_type SET p4k_uuid = ? WHERE id = ?",
                  UUID.randomUUID(),
                  type.getId());
            });

    Future<ShipTypeDto> override =
        race.startWaiting(
            null,
            () ->
                transactions.execute(
                    _ -> overrides.change(type.getId(), ConceptOverride.FLIGHT_READY, 0L)));

    apply.commit();
    assertThat(LockRace.finish(override).conceptOverride().state())
        .isEqualTo(ConceptOverride.FLIGHT_READY);
  }

  @Test
  void theSettlementAfterAnApplyWaitsForACatalogueTriggerHoldingTheLoanerGrantsLock()
      throws Exception {
    double settledBefore = settledAfterApply();
    ConceptShipGrants before = settlement.beforeApply();
    LockRace.Held<Integer> trigger = race.hold(null, shipTypes::lockLoanerGrants);

    Future<Void> settle =
        race.startWaiting(
            null,
            () -> {
              settlement.afterApply(UUID.randomUUID(), TAG, before);
              return null;
            });

    trigger.commit();
    LockRace.finish(settle);
    assertThat(settledAfterApply()).isEqualTo(settledBefore + 1);
  }

  /**
   * Reads how many settlements after an APPLY committed.
   *
   * @return the count
   */
  private double settledAfterApply() {
    return meterRegistry
        .get(CatalogueMetricNames.P4K_LOANER_SETTLEMENTS)
        .tag(CatalogueMetricNames.TAG_SOURCE, CatalogueMetricNames.SETTLED_BY_APPLY)
        .tag(MetricNames.TAG_OUTCOME, MetricNames.OUTCOME_SUCCEEDED)
        .counter()
        .count();
  }

  /**
   * Commits a ship type without a P4K GUID the APPLY of a test writes.
   *
   * @return the ship type
   */
  private @NotNull ShipType shipType() {
    ShipType type = new ShipType();
    type.setName(TAG + " Hull");
    ShipType saved = shipTypes.saveAndFlush(type);
    committed.shipType(saved.getId());
    return saved;
  }
}
