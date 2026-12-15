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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.ReputationAuditEventType;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.reputation.api.ReputationPatchReset;
import de.greluc.krt.profit.basetool.backend.reputation.api.ReputationResetCount;
import java.time.Instant;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clears the standings a game patch reset (REQ-PATCH-019): every standing last stored before the
 * live time goes, one summary event records the reset, and the open pages of the members who held
 * them and the unit overviews refresh after the commit.
 */
@Service
@RequiredArgsConstructor
public class ReputationPatchResetService implements ReputationPatchReset {

  private final MemberReputationRepository repository;
  private final AuditRecorder auditRecorder;
  private final LiveSyncPublisher liveSyncPublisher;
  private final ReputationUnitLiveSync unitLiveSync;

  @Override
  @Transactional(readOnly = true)
  public @NotNull ReputationResetCount countResettable(@NotNull Instant liveAt) {
    return new ReputationResetCount(
        repository.countStoredBefore(liveAt), repository.countMembersStoredBefore(liveAt));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull ReputationResetCount reset(
      @NotNull Instant liveAt, @NotNull UUID patchChangeId, @NotNull String patchLabel) {
    List<MemberReputation> standings = repository.lockStoredBeforeOrderById(liveAt);
    NavigableSet<UUID> members =
        standings.stream()
            .map(MemberReputation::getUserId)
            .collect(Collectors.toCollection(TreeSet::new));
    repository.deleteAll(standings);
    auditRecorder.record(
        ReputationAuditEventType.REPUTATION_STANDINGS_RESET_BY_PATCH,
        patchChangeId,
        patchLabel,
        null,
        AuditDetails.of("cleared", standings.size())
            .with("members", members.size())
            .with("patchChange", patchChangeId));
    if (!standings.isEmpty()) {
      unitLiveSync.standingsChanged();
      members.forEach(member ->
          liveSyncPublisher.publishAfterCommit(
              LiveSyncTopic.of(LiveSyncTopicClass.REPUTATION_OWN, member),
              List.of(ReputationUnitLiveSync.STANDINGS)));
    }
    return new ReputationResetCount(standings.size(), members.size());
  }
}
