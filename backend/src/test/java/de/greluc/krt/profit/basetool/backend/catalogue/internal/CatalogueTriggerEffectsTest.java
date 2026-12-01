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

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantTrigger;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantsObserver;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * A catalogue trigger's settlement hands the loaner observers the concept types it regranted and
 * refreshes the open loaner matrix pages and the column „Loaner" of {@code /ship-data} only when it
 * can have changed what they show (REQ-HANGAR-040, REQ-ADMIN-001, ADR-0421 amendment 3): a trigger
 * that writes the matrix's own pairs, settings or names always, any other only when the catalogue's
 * side of the pages changed since its start.
 */
@ExtendWith(MockitoExtension.class)
class CatalogueTriggerEffectsTest {

  private static final UUID KRAKEN = UUID.fromString("10c40000-0000-4000-8000-0000000000c1");

  @Mock private ConceptMarkRecorder conceptMarkRecorder;
  @Mock private LoanerGrantsObserver loanerObserver;
  @Mock private LoanerGrantsLock grantsLock;
  @Mock private CatalogueAdminLiveSync adminLiveSync;
  @Mock private CatalogueLoanersLiveSync loanersLiveSync;

  private CatalogueTriggerEffects effects;

  @BeforeEach
  void setUp() {
    effects =
        new CatalogueTriggerEffects(
            conceptMarkRecorder,
            List.of(loanerObserver),
            grantsLock,
            adminLiveSync,
            loanersLiveSync);
  }

  @Test
  void aP4kSettlementThatChangedNothingShownRefreshesNeitherTheMatrixPagesNorTheLoanerColumn() {
    p4kSettlement(new LoanerCatalogueChange(Set.of(), false));

    verifyNoInteractions(adminLiveSync, loanersLiveSync);
  }

  @Test
  void aP4kSettlementThatChangedWhatIsShownRefreshesTheMatrixPagesAndTheLoanerColumn() {
    p4kSettlement(new LoanerCatalogueChange(Set.of(), true));

    verify(adminLiveSync).loanerMatrixChanged();
    verify(loanersLiveSync).loanersChanged();
  }

  @Test
  void aMatrixWriteRefreshesTheMatrixPagesAndTheLoanerColumnWhateverTheCatalogueDid() {
    when(grantsLock.compareWithStart()).thenReturn(new LoanerCatalogueChange(Set.of(), false));
    when(loanerObserver.loanerGrantsChanged(LoanerGrantTrigger.PAIR_OVERRIDE, List.of(), Set.of()))
        .thenReturn(LoanerGrantOutcome.NONE);

    effects.settle(LoanerGrantTrigger.PAIR_OVERRIDE);

    verify(adminLiveSync).loanerMatrixChanged();
    verify(loanersLiveSync).loanersChanged();
  }

  @Test
  void theLoanerObserversHearTheRegrantedConceptTypes() {
    p4kSettlement(new LoanerCatalogueChange(Set.of(KRAKEN), true));

    verify(loanerObserver)
        .loanerGrantsChanged(LoanerGrantTrigger.CONCEPT_MARK, List.of(), Set.of(KRAKEN));
  }

  /**
   * Settles a P4K write that moved no concept mark, the lock reporting the given change.
   *
   * @param change what the lock reports since the trigger's start
   */
  private void p4kSettlement(LoanerCatalogueChange change) {
    when(conceptMarkRecorder.record(ConceptMarkCause.P4K, List.of())).thenReturn(List.of());
    when(grantsLock.compareWithStart()).thenReturn(change);
    when(loanerObserver.loanerGrantsChanged(
            LoanerGrantTrigger.CONCEPT_MARK, List.of(), change.regranted()))
        .thenReturn(LoanerGrantOutcome.NONE);

    effects.settle(LoanerGrantTrigger.CONCEPT_MARK, ConceptMarkCause.P4K, List.of());
  }
}
