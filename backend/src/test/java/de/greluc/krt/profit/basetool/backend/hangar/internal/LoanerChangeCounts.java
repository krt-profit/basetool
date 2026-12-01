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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Plays the commit of a rolled-back test transaction for the loaner change counter alone: the
 * counter counts a trigger's changes at its commit ({@code basetool_loaner_changes_total}), which a
 * test transaction never reaches, while every other commit effect stays unplayed.
 */
public final class LoanerChangeCounts {

  private LoanerChangeCounts() {}

  /**
   * Runs a trigger and then counts the loaner changes it would count at its commit.
   *
   * @param trigger the trigger, run inside the test's transaction
   */
  public static void countedAtCommit(@NotNull Runnable trigger) {
    List<TransactionSynchronization> before =
        TransactionSynchronizationManager.getSynchronizations();
    trigger.run();
    TransactionSynchronizationManager.getSynchronizations().stream()
        .filter(sync -> sync instanceof LoanerMetrics.CountOnCommit)
        .filter(sync -> before.stream().noneMatch(earlier -> earlier == sync))
        .forEach(TransactionSynchronization::afterCommit);
  }
}
