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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The loaner-grants lock notes the concept-ship grants a catalogue trigger starts from, and each
 * settlement of the transaction hears the concept types regranted since the last one
 * (REQ-HANGAR-013, ADR-0421 amendment 2); without a known start every concept type counts.
 */
@ExtendWith(MockitoExtension.class)
class LoanerGrantsLockTest {

  private static final UUID KRAKEN = UUID.fromString("10c40000-0000-4000-8000-000000000001");
  private static final UUID ODIN = UUID.fromString("10c40000-0000-4000-8000-000000000002");
  private static final UUID POLARIS = UUID.fromString("10c40000-0000-4000-8000-0000000000a1");
  private static final UUID MOLE = UUID.fromString("10c40000-0000-4000-8000-0000000000a2");

  private static final Set<LoanerPair> POLARIS_FOR_KRAKEN = Set.of(new LoanerPair(KRAKEN, POLARIS));
  private static final Set<LoanerPair> MOLE_FOR_KRAKEN = Set.of(new LoanerPair(KRAKEN, MOLE));

  @Mock private ShipTypeRepository shipTypes;
  @Mock private LoanerGrants grants;

  private LoanerGrantsLock lock;

  @BeforeEach
  void setUp() {
    TransactionSynchronizationManager.initSynchronization();
    lock = new LoanerGrantsLock(shipTypes, grants);
  }

  @AfterEach
  void tearDown() {
    TransactionSynchronizationManager.clear();
  }

  @Test
  void theLockTakesTheGlobalLoanerGrantsLock() {
    conceptShips(POLARIS_FOR_KRAKEN);

    lock.lock();

    verify(shipTypes).lockLoanerGrants();
  }

  @Test
  void aTriggerThatChangesNoGrantRegrantsNothing() {
    conceptShips(POLARIS_FOR_KRAKEN);
    lock.lock();

    assertThat(lock.regranted()).isEmpty();
  }

  @Test
  void aTriggerThatChangesAGrantRegrantsItsConceptType() {
    conceptShips(POLARIS_FOR_KRAKEN, MOLE_FOR_KRAKEN);
    lock.lock();

    assertThat(lock.regranted()).containsExactly(KRAKEN);
  }

  @Test
  void aSecondSettlementComparesWithTheFirst() {
    conceptShips(POLARIS_FOR_KRAKEN, MOLE_FOR_KRAKEN, MOLE_FOR_KRAKEN);
    lock.lock();
    lock.regranted();

    assertThat(lock.regranted()).isEmpty();
  }

  @Test
  void aSecondLockKeepsTheStartOfTheTransaction() {
    conceptShips(POLARIS_FOR_KRAKEN, MOLE_FOR_KRAKEN);
    lock.lock();
    lock.lock();

    assertThat(lock.regranted()).containsExactly(KRAKEN);
  }

  @Test
  void aLockSinceEarlierGrantsComparesWithThem() {
    conceptShips(POLARIS_FOR_KRAKEN);

    lock.lockSince(new ConceptShipGrants(Map.of(KRAKEN, Set.of(MOLE), ODIN, Set.of())));

    assertThat(lock.regranted()).containsExactlyInAnyOrder(KRAKEN, ODIN);
  }

  @Test
  void aLockWithoutAStartCountsEveryConceptType() {
    when(shipTypes.findConceptShipIds()).thenReturn(List.of(KRAKEN, ODIN));
    when(grants.grantedBy(List.of(KRAKEN, ODIN))).thenReturn(POLARIS_FOR_KRAKEN);

    lock.lockWithoutStart();

    assertThat(lock.regranted()).containsExactlyInAnyOrder(KRAKEN, ODIN);
    verify(shipTypes).lockLoanerGrants();
  }

  @Test
  void aSettlementWithoutTheLocksNoteCountsEveryConceptType() {
    conceptShips(POLARIS_FOR_KRAKEN);

    assertThat(lock.regranted()).containsExactly(KRAKEN);
  }

  /**
   * Makes the Kraken the only concept ship, granting what each read in turn names.
   *
   * @param reads what the Kraken grants at the first read, the second and so on
   */
  @SafeVarargs
  private void conceptShips(Set<LoanerPair>... reads) {
    when(shipTypes.findConceptShipIds()).thenReturn(List.of(KRAKEN));
    var stubbing = when(grants.grantedBy(List.of(KRAKEN))).thenReturn(reads[0]);
    for (int read = 1; read < reads.length; read++) {
      stubbing = stubbing.thenReturn(reads[read]);
    }
  }
}
