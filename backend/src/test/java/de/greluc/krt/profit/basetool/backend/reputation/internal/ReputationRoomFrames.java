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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Plays the commit of a rolled-back test transaction for the live-sync frames alone and reads what
 * reached the reputation rooms (REQ-REP-007, REQ-PATCH-019), so a frame sent before the commit
 * fails.
 */
final class ReputationRoomFrames {

  /** The canonical name of the global unit reputation room. */
  static final String UNITS_ROOM =
      LiveSyncTopic.global(LiveSyncTopicClass.REPUTATION_UNITS).canonical();

  private ReputationRoomFrames() {}

  /**
   * Returns the canonical name of a member's own standings room.
   *
   * @param member the member's {@code app_user.id}
   * @return the room's canonical name
   */
  static @NotNull String ownRoom(@NotNull UUID member) {
    return LiveSyncTopic.of(LiveSyncTopicClass.REPUTATION_OWN, member).canonical();
  }

  /**
   * Checks that no frame left before the commit, then plays the commit of the live-sync frames
   * alone.
   *
   * @param entityManager flushes the pending writes first
   * @param publisher the spied publisher, its publishing stubbed out
   * @return the canonical rooms published with {@code standings}, in publishing order, with repeats
   */
  static @NotNull List<String> atCommit(
      @NotNull EntityManager entityManager, @NotNull LiveSyncPublisher publisher) {
    entityManager.flush();
    verify(publisher, never()).publish(any(), anyList());
    TransactionSynchronizationManager.getSynchronizations().stream()
        .filter(sync -> sync.getClass().getEnclosingClass() == LiveSyncPublisher.class)
        .forEach(TransactionSynchronization::afterCommit);
    ArgumentCaptor<LiveSyncTopic> topics = ArgumentCaptor.forClass(LiveSyncTopic.class);
    verify(publisher, atLeast(0))
        .publish(topics.capture(), eq(List.of(ReputationUnitLiveSync.STANDINGS)));
    return topics.getAllValues().stream().map(LiveSyncTopic::canonical).toList();
  }
}
