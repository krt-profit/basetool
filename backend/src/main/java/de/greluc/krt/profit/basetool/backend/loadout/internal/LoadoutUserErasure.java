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
import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureParticipant;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ends the member's shares, removes the reports about them (REQ-LOADOUT-050) and records how many
 * loadouts and shares go when an account's deletion removes the member's ships (REQ-LOADOUT-021,
 * REQ-LOADOUT-045). It runs before the hangar deletes the ships, whose rows take their loadouts
 * along.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class LoadoutUserErasure implements UserErasureParticipant {

  static final int POSITION = 25;

  private final LoadoutRepository loadouts;
  private final LoadoutShares shares;
  private final LoadoutShareReportRepository reports;
  private final LoadoutValueReportRepository valueReports;
  private final ShareCodes shareCodes;
  private final AuditRecorder auditRecorder;
  private final LoadoutLiveSync liveSync;

  @Override
  public @NotNull Phase phase() {
    return Phase.DELETE;
  }

  @Override
  public int position() {
    return POSITION;
  }

  /**
   * Records one summary event when the member has loadouts. An open report the member made on
   * another's share stays without reporter and text. The administrators' open page hears when
   * reports or a ban go.
   *
   * @param userId the departing member's {@code app_user.id}
   * @param fallbackAdminId unused
   * @return an empty map; the deletion's own audit rows count no loadouts
   */
  @Override
  public @NotNull Map<Erased, Integer> erase(@NotNull UUID userId, @NotNull UUID fallbackAdminId) {
    int touched =
        reports.deleteAboutAndClosedBy(userId)
            + reports.anonymizeBy(userId)
            + valueReports.deleteBy(userId);
    if (touched > 0) {
      liveSync.reportsChanged();
    }
    if (shareCodes.isBanned(userId)) {
      liveSync.bansChanged();
    }
    long held = loadouts.countByOwnerId(userId);
    if (held > 0) {
      int ended = shares.endOfOwner(userId).size();
      auditRecorder.record(
          LoadoutAuditEventType.LOADOUTS_PURGED_ON_USER_DELETION,
          null,
          null,
          userId,
          AuditDetails.of("loadouts", held).with("shares", ended));
    }
    return Map.of();
  }
}
