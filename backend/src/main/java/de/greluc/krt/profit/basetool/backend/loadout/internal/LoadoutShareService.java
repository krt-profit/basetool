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
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutShared;
import de.greluc.krt.profit.basetool.backend.loadout.api.SharedOnShip;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingRefusedException;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Starts and ends the share of a loadout for its owner (REQ-LOADOUT-037, REQ-LOADOUT-040). */
@Service
@RequiredArgsConstructor
@Transactional
public class LoadoutShareService {

  private final LoadoutShips ships;
  private final LoadoutShares shares;
  private final LoadoutRepository loadouts;
  private final AuditRecorder auditRecorder;

  /**
   * Shares a loadout; one that is shared keeps its code and records nothing.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @return the running share
   * @throws NotFoundException when no ship of the member has such a loadout
   * @throws LoadoutRefusedException when the loadout is dormant
   * @throws SharingRefusedException when the member is banned from sharing
   */
  public @NotNull LoadoutShareDto share(@NotNull UUID userId, @NotNull UUID loadoutId) {
    return LoadoutShareDto.of(loadoutId, start(userId, loadoutId).code());
  }

  /**
   * Shares a loadout as {@link #share} does and tells whether it was shared before.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @return the running share
   * @throws NotFoundException when no ship of the member has such a loadout
   * @throws LoadoutRefusedException when the loadout is dormant
   * @throws SharingRefusedException when the member is banned from sharing
   */
  public @NotNull LoadoutShared start(@NotNull UUID userId, @NotNull UUID loadoutId) {
    shares.prepareStart(userId);
    Ship ship = ships.lockCarryingOf(userId, loadoutId);
    Optional<ShareCode> running = shares.codeOf(loadoutId);
    if (running.isPresent()) {
      return shared(loadoutId, running.get(), false);
    }
    ShareCode code = shares.start(loadoutId, userId);
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_SHARED,
        loadoutId,
        ship.getShipType().getName(),
        userId,
        null);
    return shared(loadoutId, code, true);
  }

  /**
   * Ends the share of a loadout, a dormant one included; without a share nothing happens.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @throws NotFoundException when no ship of the member has such a loadout
   */
  public void end(@NotNull UUID userId, @NotNull UUID loadoutId) {
    Ship ship = ships.lockOf(userId, loadoutId);
    if (shares.end(loadoutId)) {
      auditRecorder.record(
          LoadoutAuditEventType.LOADOUT_SHARE_ENDED,
          loadoutId,
          ship.getShipType().getName(),
          userId,
          AuditDetails.of("endedBy", LoadoutShareEnd.OWNER));
    }
  }

  /**
   * Finds what some running shares of a member show.
   *
   * @param userId the owner's {@code app_user.id}
   * @param shareIds the shares' ids
   * @return those that run and are the member's shares of a loadout
   */
  @NotNull
  @Unmodifiable
  List<SharedOnShip> running(@NotNull UUID userId, @NotNull Set<UUID> shareIds) {
    Map<UUID, UUID> shareOf = new HashMap<>(shares.shareIdsOf(userId));
    shareOf.values().retainAll(shareIds);
    return shareOf.isEmpty()
        ? List.of()
        : loadouts.findLoadoutsWithShip(shareOf.keySet()).stream()
            .map(loadout ->
                new SharedOnShip(
                    Objects.requireNonNull(shareOf.get(loadout.loadoutId())),
                    loadout.loadoutId(),
                    loadout.shipId()))
            .toList();
  }

  /**
   * Ends the shares of some loadouts whose ships the caller holds locked.
   *
   * @param userId the owner's {@code app_user.id}
   * @param loadoutIds the loadouts
   * @param endedBy who ends them
   * @return how many shares ended
   */
  int endAll(
      @NotNull UUID userId,
      @NotNull Collection<UUID> loadoutIds,
      @NotNull LoadoutShareEnd endedBy) {
    List<UUID> ended = shares.endAll(loadoutIds);
    if (!ended.isEmpty()) {
      loadouts
          .findLoadoutsWithShip(ended)
          .forEach(loadout ->
              auditRecorder.record(
                  LoadoutAuditEventType.LOADOUT_SHARE_ENDED,
                  loadout.loadoutId(),
                  loadout.shipTypeName(),
                  userId,
                  AuditDetails.of("endedBy", endedBy)));
    }
    return ended.size();
  }

  private @NotNull LoadoutShared shared(
      @NotNull UUID loadoutId, @NotNull ShareCode code, boolean started) {
    return new LoadoutShared(shares.shareIdOf(loadoutId).orElseThrow(), code, started);
  }
}
