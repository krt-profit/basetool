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
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKindOwner;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Answers the module of the share codes for loadouts (REQ-LOADOUT-037, REQ-LOADOUT-042). */
@Component
@RequiredArgsConstructor
class SharedLoadoutOwner implements ShareKindOwner {

  private final LoadoutRepository loadouts;
  private final LoadoutShares shares;
  private final AuditRecorder auditRecorder;
  private final LoadoutLiveSync liveSync;

  @Override
  public @NotNull ShareKind kind() {
    return ShareKind.LOADOUT;
  }

  /**
   * Opens every stored loadout, a dormant one included.
   *
   * @param targetId the loadout
   * @param memberId the reader, who needs nothing but the code
   * @return {@code true} while the loadout exists
   */
  @Override
  @Transactional(readOnly = true)
  public boolean opensFor(@NotNull UUID targetId, @NotNull UUID memberId) {
    return loadouts.existsById(targetId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int endSharesOf(@NotNull UUID ownerId) {
    List<UUID> ended = shares.endOfOwner(ownerId);
    if (ended.isEmpty()) {
      return 0;
    }
    for (LoadoutOfShip loadout : loadouts.findLoadoutsWithShip(ended)) {
      auditRecorder.record(
          LoadoutAuditEventType.LOADOUT_SHARE_ENDED,
          loadout.loadoutId(),
          loadout.shipTypeName(),
          ownerId,
          AuditDetails.of("endedBy", LoadoutShareEnd.BAN));
    }
    liveSync.loadoutsChanged(ownerId);
    return ended.size();
  }
}
