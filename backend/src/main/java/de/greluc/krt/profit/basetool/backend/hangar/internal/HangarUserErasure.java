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

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserErasureParticipant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a departing member's ships, their loaners among them, for the account deletion. It takes
 * the member's loaner locks and then the member's ships before the account rows, mission units or
 * loadouts are locked (REQ-SEC-046, REQ-HANGAR-036), so a write of the member that holds one of
 * them and references the account never waits for the deletion while the deletion waits for it.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class HangarUserErasure implements PreparedUserErasureParticipant {

  static final int POSITION = 30;

  private final ShipRepository shipRepository;
  private final ShipLeavesMissionsObserver shipLeavesMissionsObserver;
  private final HangarUnitLiveSync unitLiveSync;
  private final LoanerLocks loanerLocks;
  private final LoanerRowRepository loanerRows;
  private final LoanerMetrics loanerMetrics;

  @Override
  public @NotNull Phase phase() {
    return Phase.DELETE;
  }

  @Override
  public int position() {
    return POSITION;
  }

  /**
   * Takes the shared loaner-grants lock, the member's loaner lock and the member's ships.
   *
   * @param userId the departing member's {@code app_user.id}
   */
  @Override
  public void prepareErasure(@NotNull UUID userId) {
    loanerLocks.forMembers(List.of(userId));
    shipRepository.lockIdsOwnedBy(List.of(userId));
  }

  /**
   * Releases the member's ships from the mission units that carry them (REQ-HANGAR-006), deletes
   * every ship of the member, loaners included, through one bulk delete, counts the loaners in
   * {@code basetool_loaner_changes_total{trigger="erasure"}} and tells the open overviews of the
   * org units they belonged to.
   *
   * @param userId the departing member's {@code app_user.id}
   * @param fallbackAdminId unused
   * @return the number of rows removed, loaners included, reported as {@link Erased#SHIPS}
   */
  @Override
  public @NotNull Map<Erased, Integer> erase(@NotNull UUID userId, @NotNull UUID fallbackAdminId) {
    List<UUID> units = shipRepository.findOrgUnitIdsByOwnerId(userId);
    int loaners = Math.toIntExact(loanerRows.countLoanersOf(userId));
    shipLeavesMissionsObserver.beforeOwnerShipsDelete(userId);
    int deleted = shipRepository.deleteByOwnerId(userId);
    if (deleted > 0) {
      unitLiveSync.unitsChanged(units);
    }
    loanerMetrics.count(LoanerTrigger.ERASURE, 0, loaners);
    return Map.of(Erased.SHIPS, deleted);
  }
}
