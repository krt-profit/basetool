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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeUndoRunningException;
import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Lets the undos of one member run one after the other (REQ-XCH-022). */
@Component
@RequiredArgsConstructor
class ExchangeUndoLock {

  /** How long a member's own undo waits for another one before it is refused. */
  private static final Duration MEMBER_WAIT = Duration.ofMillis(500);

  private final ExchangeJournalRepository journalRepository;
  private final LockWaitBound waitBound;

  /**
   * Takes the member's undo lock until the transaction ends.
   *
   * @param member the member
   * @param run whether an administrator's run undoes, which waits up to {@link
   *     LockWaitBound#MEMBER_WRITE} and tries again
   * @throws ExchangeUndoRunningException when another undo holds the lock past the bound of the
   *     member's own undo; the transaction can only roll back
   * @throws PessimisticLockingFailureException when another undo holds the lock past the bound of a
   *     run; the transaction can only roll back
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void take(@NotNull UUID member, boolean run) {
    if (run) {
      waitBound.within(LockWaitBound.MEMBER_WRITE, () -> journalRepository.lockUndo(member));
      return;
    }
    try {
      waitBound.within(MEMBER_WAIT, () -> journalRepository.lockUndo(member));
    } catch (PessimisticLockingFailureException e) {
      throw new ExchangeUndoRunningException(e);
    }
  }
}
