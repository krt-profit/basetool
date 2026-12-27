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

package de.greluc.krt.profit.basetool.backend.kernel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** When state made stale by a transaction is retired. */
class FirstAtCommitTest {

  private final List<String> steps = new ArrayList<>();

  private final TransactionTemplate transactions =
      new TransactionTemplate(new RecordingTransactionManager());

  @Test
  @DisplayName("the action runs ahead of a step registered before it, and once")
  void theActionRunsFirst() {
    transactions.executeWithoutResult(_ -> {
      atTheCommit(() -> steps.add("announce"));
      FirstAtCommit.run(() -> steps.add("retire"));
      steps.add("write");
    });

    assertThat(steps).containsExactly("write", "retire", "announce");
  }

  @Test
  @DisplayName("a rollback runs nothing")
  void aRollbackRunsNothing() {
    transactions.executeWithoutResult(status -> {
      FirstAtCommit.run(() -> steps.add("retire"));
      status.setRollbackOnly();
    });

    assertThat(steps).isEmpty();
  }

  @Test
  @DisplayName("a commit whose outcome is unknown counts as one")
  void anUnknownOutcomeCountsAsACommit() {
    TransactionTemplate failing =
        new TransactionTemplate(
            new RecordingTransactionManager() {
              @Override
              protected void doCommit(DefaultTransactionStatus status) {
                throw new TransactionSystemException("the connection broke");
              }
            });

    assertThatExceptionOfType(TransactionSystemException.class)
        .isThrownBy(
            () -> failing.executeWithoutResult(_ -> FirstAtCommit.run(() -> steps.add("retire"))));

    assertThat(steps).containsExactly("retire");
  }

  @Test
  @DisplayName("an action asked for by a step of the commit is not lost")
  void anActionAskedForAtTheCommitRuns() {
    transactions.executeWithoutResult(
        _ -> atTheCommit(() -> FirstAtCommit.run(() -> steps.add("retire"))));

    assertThat(steps).containsExactly("retire");
  }

  @Test
  @DisplayName("outside a transaction the action runs at once")
  void outsideATransactionItRunsAtOnce() {
    FirstAtCommit.run(() -> steps.add("retire"));

    assertThat(steps).containsExactly("retire");
  }

  @Test
  @DisplayName("a method that holds no transaction runs the action at once")
  void aMethodWithoutATransactionRunsItAtOnce() {
    transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);

    transactions.executeWithoutResult(_ -> {
      FirstAtCommit.run(() -> steps.add("retire"));
      steps.add("announce");
    });

    assertThat(steps).containsExactly("retire", "announce");
  }

  private static void atTheCommit(Runnable step) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            step.run();
          }
        });
  }
}
