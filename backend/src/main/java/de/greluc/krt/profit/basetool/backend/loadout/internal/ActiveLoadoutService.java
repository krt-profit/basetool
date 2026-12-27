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
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Marks which loadout of a ship is active (REQ-LOADOUT-002). The mark has the ship's own counter,
 * so it conflicts with no edit of a loadout or of the ship (REQ-LOADOUT-015).
 *
 * <p>The writes run in the transaction of {@link LoadoutCommandService} or {@link
 * LoadoutBatchService}, which has checked the limits. They decide everything before they write.
 */
@Service
@RequiredArgsConstructor
public class ActiveLoadoutService {

  private static final String STATE = "state";

  private final ActiveLoadoutRepository marks;
  private final LoadoutRepository loadouts;
  private final LoadoutShips ships;
  private final AuditRecorder auditRecorder;

  /**
   * Reads which loadout of a ship is active.
   *
   * @param shipId the ship
   * @return the active loadout, or none, and the ship's counter
   */
  @Transactional(readOnly = true)
  public @NotNull ActiveLoadoutDto of(@NotNull UUID shipId) {
    return LoadoutDtos.active(marks.findById(shipId).orElseGet(() -> new ActiveLoadout(shipId)));
  }

  /**
   * Marks a loadout of one of the member's ships active, or leaves none active. A write that keeps
   * the state changes and records nothing, so the time of the mark stays.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @param request the loadout to mark, or none, and the counter the caller last saw
   * @return the ship's mark after the write
   * @throws NotFoundException when the member has no such ship or the ship no such loadout
   * @throws de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException when the
   *     ship's type carries no loadouts
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  public @NotNull ActiveLoadoutDto change(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull ActiveLoadoutRequest request) {
    final Ship ship = ships.lockCarrying(userId, shipId);
    ActiveLoadout mark = lockedMark(shipId);
    OptimisticLock.checkRequired(
        mark.getMarkVersion(), request.activeVersion(), ActiveLoadout.class, shipId);
    UUID wanted = request.loadoutId();
    UUID former = mark.getLoadoutId();
    if (wanted != null && !loadouts.existsByIdAndShipId(wanted, shipId)) {
      throw new NotFoundException(LoadoutService.LOADOUT_NOT_FOUND);
    }
    if (Objects.equals(wanted, former)) {
      return LoadoutDtos.active(mark);
    }
    if (wanted == null) {
      mark.clear();
    } else {
      mark.mark(wanted, Instant.now().truncatedTo(ChronoUnit.MICROS));
    }
    ActiveLoadout saved = marks.saveAndFlush(mark);
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_ACTIVE_CHANGED,
        wanted == null ? former : wanted,
        ship.getShipType().getName(),
        userId,
        AuditDetails.of(STATE, wanted == null ? MarkState.CLEARED : MarkState.SET));
    return LoadoutDtos.active(saved);
  }

  /**
   * Leaves a ship without an active loadout when the given one is active, before that loadout is
   * deleted. The deletion's own event covers it.
   *
   * @param shipId the locked ship
   * @param loadoutId the loadout that goes
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void release(@NotNull UUID shipId, @NotNull UUID loadoutId) {
    ActiveLoadout mark = lockedMark(shipId);
    if (loadoutId.equals(mark.getLoadoutId())) {
      mark.clear();
      marks.saveAndFlush(mark);
    }
  }

  /**
   * Locks a ship's mark, which the reset of a patch writes without the ship's lock.
   *
   * @param shipId the locked ship
   * @return the stored mark, or a new unmarked one
   */
  private @NotNull ActiveLoadout lockedMark(@NotNull UUID shipId) {
    return marks.lockOf(shipId).orElseGet(() -> new ActiveLoadout(shipId));
  }

  /** What a write did to the mark, as its audit row names it. */
  private enum MarkState {

    /** A loadout was marked active, in place of another one or of none. */
    SET,

    /** No loadout is active any more. */
    CLEARED
  }
}
