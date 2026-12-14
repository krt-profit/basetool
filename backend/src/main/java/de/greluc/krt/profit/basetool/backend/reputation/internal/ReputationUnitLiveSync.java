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

import de.greluc.krt.profit.basetool.backend.identity.api.events.AccountErasedEvent;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.orgunit.api.events.OrgUnitMembershipChangedEvent;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Tells the open unit reputation overviews that standings or a unit's members changed (REQ-REP-007,
 * REQ-ORG-033): one frame to the all-units room after the commit, never for a rolled-back write.
 * Each viewer re-reads its own scoped view, so the frame names no unit.
 */
@Component
@RequiredArgsConstructor
public class ReputationUnitLiveSync {

  /** The section the unit overview room carries. */
  static final String STANDINGS = "standings";

  private final LiveSyncPublisher publisher;

  /** Announces that a standing was set, cleared or moved, once the transaction commits. */
  public void standingsChanged() {
    publisher.publishAfterCommit(
        LiveSyncTopic.global(LiveSyncTopicClass.REPUTATION_UNITS), List.of(STANDINGS));
  }

  /** Announces an erased account, whose standings the deletion removed with it. */
  @EventListener(AccountErasedEvent.class)
  public void onAccountErased() {
    standingsChanged();
  }

  /** Announces a member who joined or left an org unit, which changes whose standings it lists. */
  @EventListener(OrgUnitMembershipChangedEvent.class)
  public void onMembershipChanged() {
    standingsChanged();
  }
}
