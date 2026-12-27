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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.LoadoutAuditEventType;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPatchReset;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutResetCount;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutNotices;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clears the active marks a game patch outdated (REQ-LOADOUT-023).
 *
 * <p>The reset locks the marks in ascending order of their ships and no ship: a member's write
 * holds its ship and then waits for the mark, so a reset that took the ships as well could deadlock
 * with it. Such a write meets the raised counter and is refused as stale.
 */
@Service
@RequiredArgsConstructor
public class LoadoutPatchResetService implements LoadoutPatchReset {

  private final ActiveLoadoutRepository marks;
  private final AuditRecorder auditRecorder;
  private final ApplicationEventPublisher eventPublisher;
  private final LoadoutLiveSync liveSync;

  @Override
  @Transactional(readOnly = true)
  public @NotNull LoadoutResetCount countResettable(
      @NotNull Instant liveAt, @NotNull Set<UUID> endingShips) {
    List<MarkedShip> resettable =
        marks.findMarkedBefore(liveAt).stream()
            .filter(ship -> !endingShips.contains(ship.shipId()))
            .toList();
    long members = resettable.stream().map(MarkedShip::ownerId).distinct().count();
    return new LoadoutResetCount(resettable.size(), members);
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull @Unmodifiable Set<UUID> membersToReset(@NotNull Instant liveAt) {
    return marks.findMarkedBefore(liveAt).stream()
        .map(MarkedShip::ownerId)
        .collect(Collectors.toUnmodifiableSet());
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull LoadoutResetCount reset(
      @NotNull Instant liveAt, @NotNull UUID patchChangeId, @NotNull String patchLabel) {
    // A removed ship takes its mark along only once its deletion has reached the database.
    marks.flush();
    List<ActiveLoadout> outdated = marks.lockMarkedBefore(liveAt);
    List<MemberMarkCount> members = marks.countMarkedBeforeByMember(liveAt);
    outdated.forEach(ActiveLoadout::clear);
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_ACTIVE_CLEARED_BY_PATCH,
        patchChangeId,
        patchLabel,
        null,
        AuditDetails.of("ships", outdated.size())
            .with("members", members.size())
            .with("patchChange", patchChangeId));
    members.forEach(member -> {
      eventPublisher.publishEvent(
          LoadoutNotices.activeClearedByPatch(member.memberId(), patchLabel, member.ships()));
      liveSync.loadoutsChanged(member.memberId());
    });
    return new LoadoutResetCount(outdated.size(), members.size());
  }
}
