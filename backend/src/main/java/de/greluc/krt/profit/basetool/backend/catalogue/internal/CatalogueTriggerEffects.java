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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantTrigger;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantsObserver;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ConceptMarkRecorder.MovedMark;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * What every catalogue trigger that can change the loaners does once, at its end, inside its
 * transaction and under the exclusive loaner-grants lock (REQ-P4K-081, REQ-HANGAR-036): the concept
 * marks it moved go to the status observers and are recorded ({@link ConceptMarkRecorder}), then
 * the trigger goes to every {@link LoanerGrantsObserver} with the concept types it regranted since
 * its lock ({@link LoanerGrantsLock}, REQ-HANGAR-013); the reconciler among them brings the
 * members' loaners in line and tells each member once. The open loaner matrix pages and the column
 * „Loaner" of every open {@code /ship-data} page refresh after the commit when the trigger can have
 * changed what they show (REQ-HANGAR-040, REQ-ADMIN-001, ADR-0421 amendment 3): when it writes the
 * matrix's own pairs, settings or names, or when the catalogue's side of the pages, the grants and
 * every ship type's name, P4K GUID and retirement, differs from its start.
 */
@Component
@RequiredArgsConstructor
public class CatalogueTriggerEffects {

  private final ConceptMarkRecorder conceptMarkRecorder;

  /** The modules that keep loaners, the hangar. */
  private final List<LoanerGrantsObserver> loanerObservers;

  private final LoanerGrantsLock grantsLock;

  private final CatalogueAdminLiveSync liveSync;

  private final CatalogueLoanersLiveSync loanersLiveSync;

  /**
   * Settles one trigger.
   *
   * @param trigger the trigger, as the loaner observers hear it
   * @param cause the trigger, as the concept-mark audit records it
   * @param moved the ship types whose concept mark the trigger moved, each at most once; may be
   *     empty
   * @return what the trigger did to the members' loaners, for its own audit event
   */
  public @NotNull LoanerGrantOutcome settle(
      @NotNull LoanerGrantTrigger trigger,
      @NotNull ConceptMarkCause cause,
      @NotNull List<MovedMark> moved) {
    return tellLoanerObservers(trigger, conceptMarkRecorder.record(cause, moved));
  }

  /**
   * Settles one trigger that moves no concept mark, such as a loaner pair override.
   *
   * @param trigger the trigger, as the loaner observers hear it
   * @return what the trigger did to the members' loaners, for its own audit event
   */
  public @NotNull LoanerGrantOutcome settle(@NotNull LoanerGrantTrigger trigger) {
    return tellLoanerObservers(trigger, List.of());
  }

  /**
   * Hands the trigger to every loaner observer once, with the concept types it regranted, and
   * refreshes the loaner pages when it can have changed what they show.
   *
   * @param trigger the catalogue trigger the observers reconcile for
   * @param changes the status changes it moved
   * @return the sum of what the observers changed
   */
  private @NotNull LoanerGrantOutcome tellLoanerObservers(
      @NotNull LoanerGrantTrigger trigger, @NotNull List<ShipTypeStatusChange> changes) {
    LoanerCatalogueChange change = grantsLock.compareWithStart();
    LoanerGrantOutcome outcome = LoanerGrantOutcome.NONE;
    for (LoanerGrantsObserver observer : loanerObservers) {
      outcome = outcome.plus(observer.loanerGrantsChanged(trigger, changes, change.regranted()));
    }
    if (writesMatrix(trigger) || change.shownChanged()) {
      liveSync.loanerMatrixChanged();
      loanersLiveSync.loanersChanged();
    }
    return outcome;
  }

  /**
   * Whether the trigger writes what the loaner matrix names: the revision in force, a text's
   * mapping, a pair's setting or, by a merge, the types its pairs name; the pages show those
   * whatever the grants did. A concept mark moved by the P4K import or an override changes the
   * pages only through the catalogue, which the lock's snapshot covers.
   *
   * @param trigger the catalogue trigger
   * @return {@code true} for a revision, a mapping, a pair override and a ship-type merge
   */
  private static boolean writesMatrix(@NotNull LoanerGrantTrigger trigger) {
    return switch (trigger) {
      case REVISION, MAPPING, PAIR_OVERRIDE, SHIP_TYPE_MERGE -> true;
      case CONCEPT_MARK, OVERRIDE -> false;
    };
  }
}
