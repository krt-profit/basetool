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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeaveCause;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipPatchWipe;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipWipeCount;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Removes the in-game ships a game patch wiped through the ordinary deletion path (REQ-PATCH-015);
 * the hangar's trail gets one summary event instead of one per ship (REQ-PATCH-017).
 *
 * <p>Like every write that can change a member's loaners, the wipe takes the loaner locks of the
 * owners before it locks a ship and brings their loaners in line once the ships are gone
 * (REQ-HANGAR-036, ADR-0421). It locks every ship of the owners at once, since any of their loaners
 * can end or change, then the mission units of every ship and loaner that goes.
 */
@Service
@RequiredArgsConstructor
public class HangarPatchWipeService implements ShipPatchWipe {

  private final ShipRepository shipRepository;
  private final HangarShipRemoval shipRemoval;
  private final AuditRecorder auditRecorder;
  private final HangarOwnLiveSync ownLiveSync;
  private final LoanerLocks loanerLocks;
  private final LoanerHoldings loanerHoldings;
  private final ShipLeavesMissionsObserver shipLeavesMissionsObserver;

  @Override
  @Transactional(readOnly = true)
  public @NotNull ShipWipeCount countWipeable(@NotNull Instant liveAt) {
    return new ShipWipeCount(
        shipRepository.countPatchWipeable(liveAt), shipRepository.countPatchWipeableOwners(liveAt));
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull @Unmodifiable Set<UUID> endingWithWipe(@NotNull Instant liveAt) {
    Set<UUID> ending = new HashSet<>(shipRepository.findPatchWipeableIds(liveAt));
    if (!ending.isEmpty()) {
      ending.addAll(
          loanerHoldings.endingWithout(
              shipRepository.findPatchWipeableOwnerIds(liveAt), Set.copyOf(ending)));
    }
    return Set.copyOf(ending);
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull @Unmodifiable Set<UUID> ownersToWipe(@NotNull Instant liveAt) {
    return Set.copyOf(shipRepository.findPatchWipeableOwnerIds(liveAt));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockMembers(@NotNull Collection<UUID> members) {
    loanerLocks.forMembers(members);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockFurtherMembers(@NotNull Collection<UUID> members) {
    loanerLocks.forFurtherMembers(members);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull ShipWipeCount wipe(
      @NotNull Instant liveAt, @NotNull UUID patchChangeId, @NotNull String patchLabel) {
    Set<UUID> lockedOwners = ownersToWipe(liveAt);
    if (!lockedOwners.isEmpty()) {
      loanerLocks.forFurtherMembers(lockedOwners);
      shipRepository.lockIdsOwnedBy(lockedOwners);
    }
    List<Ship> ships = shipRepository.lockPatchWipeable(liveAt);
    Set<UUID> owners = new LinkedHashSet<>();
    for (Ship ship : ships) {
      UUID owner = ship.getOwner().getId();
      if (!lockedOwners.contains(owner)) {
        throw new ObjectOptimisticLockingFailureException(Ship.class, ship.getId());
      }
      owners.add(owner);
    }
    if (!ships.isEmpty()) {
      shipLeavesMissionsObserver.lockUnitsOf(endingWithWipe(liveAt));
    }
    RemovedShips removed =
        shipRemoval.remove(ships, ShipLeaveCause.DELETED, LoadoutLossNotice.ALWAYS);
    if (!owners.isEmpty()) {
      loanerHoldings.reconcile(owners, LoanerTrigger.PATCH_CHANGE);
    }
    auditRecorder.record(
        HangarAuditEventType.HANGAR_SHIPS_WIPED_BY_PATCH,
        patchChangeId,
        patchLabel,
        null,
        LoadoutAuditMarks.of(
            removed.loadouts(),
            AuditDetails.of("ships", ships.size())
                .with("owners", owners.size())
                .with("detachedUnits", removed.detachedUnits())
                .with("patchChange", patchChangeId)));
    owners.forEach(ownLiveSync::shipsChanged);
    return new ShipWipeCount(ships.size(), owners.size());
  }
}
