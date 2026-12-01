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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.PendingConceptMarks;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerReconcile.MemberChange;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The daily loaner repair run (REQ-HANGAR-036): it first settles the concept marks a P4K APPLY left
 * pending when the APPLY's own settlement failed or never ran ({@link PendingConceptMarks}), then
 * reconciles every member who holds a loaner or a ship that grants one with the trigger {@link
 * LoanerTrigger#REPAIR}, member by member, each in a transaction of its own under the member-side
 * loaner locks, so it holds the loaner-grants lock for one member at a time and waits for a
 * catalogue trigger instead of being refused. Whatever it adds or removes is a difference no
 * trigger reconciled; it is counted in {@code basetool_loaner_repairs_total} once the member's
 * repair is committed. The run cannot tell what left a member's loaners stale, a failed settlement
 * of an APPLY that moved no mark and so left nothing pending included, so a repaired member also
 * refreshes the open overview of every unit holding a concept ship of theirs (REQ-HANGAR-013).
 */
@Slf4j
@Component
@RequiredArgsConstructor
class LoanerRepairRun {

  private final LoanerHoldings holdings;
  private final MemberLoaners memberLoaners;
  private final LoanerMetrics metrics;
  private final TransactionTemplate transactions;
  private final PendingConceptMarks pendingConceptMarks;
  private final HangarLoanerGrantsLiveSync grantsLiveSync;

  /**
   * Settles the pending concept marks, then repairs every concerned member's loaners; a failed
   * settlement or a member whose repair fails is logged and skipped, and the run fails once the
   * others are repaired.
   *
   * @return how many members it checked
   * @throws IllegalStateException when the settlement or at least one member's repair failed
   */
  int repairAll() {
    Tally tally = new Tally();
    settlePendingConceptMarks(tally);
    List<UUID> members =
        Objects.requireNonNull(
            transactions.execute(_ -> holdings.affectedMembers().stream().sorted().toList()));
    for (UUID member : members) {
      try {
        LoanerReconcile reconciled =
            Objects.requireNonNull(transactions.execute(_ -> repair(member)));
        MemberChange change = reconciled.byMember().get(member);
        if (change != null) {
          metrics.countRepair(change.added().size(), change.removed().size());
          tally.repaired(change);
        }
      } catch (RuntimeException e) {
        log.warn("Repairing the loaners of member {} failed", member, e);
        tally.failed++;
      }
    }
    tally.report(members.size());
    if (tally.settlementFailed) {
      throw new IllegalStateException(
          "The pending P4K concept marks could not be settled; "
              + tally.failed
              + " member(s)' loaners could not be repaired");
    }
    if (tally.failed > 0) {
      throw new IllegalStateException(tally.failed + " member(s)' loaners could not be repaired");
    }
    return members.size();
  }

  /**
   * Settles the concept marks a P4K APPLY left pending, before the members are repaired, so their
   * repair reads the settled marks; a failure is logged and noted on the tally.
   *
   * @param tally the run's tally
   */
  private void settlePendingConceptMarks(@NotNull Tally tally) {
    try {
      if (pendingConceptMarks.settlePending()) {
        log.warn("Loaner repair: settled the concept marks a P4K APPLY left pending.");
      }
    } catch (RuntimeException e) {
      log.warn("Settling the pending P4K concept marks failed", e);
      tally.settlementFailed = true;
    }
  }

  /**
   * Takes the member's loaner locks, waiting for a catalogue trigger, and brings their loaners in
   * line, inside the caller's transaction; a member whose loaners changed has the units of their
   * concept ships refreshed after the commit.
   *
   * @param member the member whose loaners are repaired
   * @return what changed, empty when the member's loaners matched
   */
  private @NotNull LoanerReconcile repair(@NotNull UUID member) {
    memberLoaners.lockWaiting(member);
    LoanerReconcile reconciled = memberLoaners.settle(member, LoanerTrigger.REPAIR);
    if (reconciled.byMember().containsKey(member)) {
      grantsLiveSync.memberRepaired(member);
    }
    return reconciled;
  }

  /** What one run repaired and how many members failed. */
  private static final class Tally {

    /** The members whose loaners differed. */
    private int drifted;

    /** The loaners added across them. */
    private int added;

    /** The loaners removed across them. */
    private int removed;

    /** The members whose repair failed. */
    private int failed;

    /** Whether settling the pending P4K concept marks failed. */
    private boolean settlementFailed;

    /**
     * Notes one member's committed repair.
     *
     * @param change what changed on the member's loaners
     */
    void repaired(@NotNull MemberChange change) {
      drifted++;
      added += change.added().size();
      removed += change.removed().size();
    }

    /**
     * Logs the run's summary, at {@code WARN} when a member drifted.
     *
     * @param checked how many members the run checked
     */
    void report(int checked) {
      if (drifted > 0) {
        log.warn(
            "Loaner repair: {} of {} member(s) drifted; {} loaner(s) added and {} removed.",
            drifted,
            checked,
            added,
            removed);
      } else {
        log.info("Loaner repair: {} member(s) checked, no drift.", checked);
      }
    }
  }
}
