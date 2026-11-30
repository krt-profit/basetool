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
 * the trigger goes to every {@link LoanerGrantsObserver}, which brings the members' loaners in line
 * and tells each member once.
 */
@Component
@RequiredArgsConstructor
public class CatalogueTriggerEffects {

  private final ConceptMarkRecorder conceptMarkRecorder;

  /** The modules that keep loaners, the hangar. */
  private final List<LoanerGrantsObserver> loanerObservers;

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
    List<ShipTypeStatusChange> changes = conceptMarkRecorder.record(cause, moved);
    LoanerGrantOutcome outcome = LoanerGrantOutcome.NONE;
    for (LoanerGrantsObserver observer : loanerObservers) {
      outcome = outcome.plus(observer.loanerGrantsChanged(trigger, changes));
    }
    return outcome;
  }
}
