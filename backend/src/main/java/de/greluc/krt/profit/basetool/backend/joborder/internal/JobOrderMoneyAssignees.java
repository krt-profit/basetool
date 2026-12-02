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

package de.greluc.krt.profit.basetool.backend.joborder.internal;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.events.JobOrderNotices.AssignmentCause;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Makes the account behind effective money on an aUEC order one of its assignees (REQ-ORDERS-080):
 * the depositor of a Kartellbank deposit once the Bank posted it, and the member who records a
 * unit's money commitment. Only an active account counts, never a written name, and an account
 * already assigned stays as it is.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class JobOrderMoneyAssignees {
  private final UserRepository users;
  private final UserService userService;
  private final JobOrderAssigneeEntries entries;
  private final JobOrderQueueFrame queueFrame;
  private final LiveSyncPublisher liveSync;
  private final JobOrderAutoEnrollmentMetrics metrics;

  /**
   * Assigns the depositor of the attempt the Bank has just posted, when it is a deposit of new
   * provision paid by an account.
   *
   * @param order the locked order the posting credits
   * @param attempt the attempt in its posted state
   */
  void bankPosted(@NotNull JobOrder order, @NotNull JobOrderLinkedMoneyAttempt attempt) {
    UUID depositor = attempt.depositingAccount();
    if (depositor != null) {
      assign(order, depositor, AssignmentCause.BANK_DEPOSIT);
    }
  }

  /**
   * Assigns the member who has just recorded or revised a unit's money commitment.
   *
   * @param order the locked order carrying the commitment
   */
  void commitmentRecorded(@NotNull JobOrder order) {
    UUID recorder = userService.currentActor().id();
    if (recorder != null) {
      assign(order, recorder, AssignmentCause.MONEY_COMMITMENT);
    }
  }

  private void assign(
      @NotNull JobOrder order, @NotNull UUID userId, @NotNull AssignmentCause cause) {
    if (JobOrderAssigneeEntries.assigned(order, userId)) {
      return;
    }
    User user = users.findById(userId).filter(User::isActiveAccount).orElse(null);
    if (user == null) {
      return;
    }
    ActorRef actor = userService.currentActor();
    entries.add(order, user, actor, cause);
    metrics.assigneeAdded(cause);
    liveSync.publishAfterCommit(
        LiveSyncTopic.of(LiveSyncTopicClass.ORDER, order.getId()), List.of("assignees"));
    queueFrame.publish(order);
  }
}
