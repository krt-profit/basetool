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

import de.greluc.krt.profit.basetool.backend.admin.api.events.HangarNotices;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLockWait;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarRelocationGuard.LockedShips;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.scope.api.AccessGateService;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clears the {@code fitted} mark on the ships of the units the caller reaches as officer, and tells
 * each owner how many of their ships it cleared (REQ-HANGAR-007).
 *
 * <p>The reset records one {@code HANGAR_FITTED_RESET} audit event when it cleared anything and
 * announces the units of the cleared ships (REQ-HANGAR-013).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HangarFittedResetService {

  private final ShipRepository shipRepository;
  private final ShipLockWait shipLockWait;
  private final RequestScopeResolver requestScopeResolver;
  private final AccessGateService accessGateService;
  private final AuditRecorder auditRecorder;
  private final ApplicationEventPublisher eventPublisher;
  private final UserService userService;
  private final HangarUnitLiveSync unitLiveSync;
  private final HangarRelocationGuard relocationGuard;

  /**
   * Clears the {@code fitted} flag on every ship of the units in the caller's scope in which the
   * caller holds officer reach; in the admin all-squadrons mode on every ship. Ships a pending
   * relocation locks for the caller stay as they are (REQ-PATCH-023).
   *
   * @throws de.greluc.krt.profit.basetool.backend.hangar.api.ShipsBusyException when another write
   *     held one of the ships past the bound
   */
  @Transactional
  public void resetAllFittedStatus() {
    ScopePredicate scope = officerResetScope(requestScopeResolver.currentScopePredicate());
    LockedShips locked =
        relocationGuard.lockedFor(
            countFitted(scope, LockedShips.NONE).stream()
                .map(ShipRepository.OwnerShipCount::getOwnerId)
                .toList());
    shipLockWait.bounded(() ->
        shipRepository.lockFittedScoped(
            scope.adminAllScope(),
            scope.activeOrgUnitId(),
            scope.memberOrgUnitIds(),
            locked.owners(),
            locked.before()));
    List<ShipRepository.OwnerShipCount> perOwner = countFitted(scope, locked);
    List<UUID> units =
        shipRepository.findFittedOrgUnitIdsScoped(
            scope.adminAllScope(),
            scope.activeOrgUnitId(),
            scope.memberOrgUnitIds(),
            locked.owners(),
            locked.before());
    int reset =
        shipRepository.resetAllFittedScoped(
            scope.adminAllScope(),
            scope.activeOrgUnitId(),
            scope.memberOrgUnitIds(),
            locked.owners(),
            locked.before());
    if (reset > 0) {
      auditRecorder.record(
          HangarAuditEventType.HANGAR_FITTED_RESET,
          null,
          null,
          null,
          AuditDetails.of("ships", reset).with("allUnits", scope.adminAllScope()));
      ActorRef actor = userService.currentActor();
      for (ShipRepository.OwnerShipCount owner : perOwner) {
        eventPublisher.publishEvent(
            HangarNotices.fittedReset(owner.getOwnerId(), owner.getShipCount(), actor));
      }
      unitLiveSync.unitsChanged(units);
    }
  }

  /**
   * Counts the fitted ships per owner that a fitted reset in {@code scope} clears.
   *
   * @param scope the reset's scope
   * @param locked the ships the reset leaves out
   * @return one row per owner with at least one such ship
   */
  private @NotNull List<ShipRepository.OwnerShipCount> countFitted(
      @NotNull ScopePredicate scope, @NotNull LockedShips locked) {
    return shipRepository.countFittedByOwnerScoped(
        scope.adminAllScope(),
        scope.activeOrgUnitId(),
        scope.memberOrgUnitIds(),
        locked.owners(),
        locked.before());
  }

  /**
   * Narrows {@code scope} to the units in which the caller holds officer reach; the admin all-scope
   * stays as it is.
   *
   * @param scope the caller's request scope
   * @return the scope the reset clears
   */
  private @NotNull ScopePredicate officerResetScope(@NotNull ScopePredicate scope) {
    if (scope.adminAllScope()) {
      return scope;
    }
    Set<UUID> candidates =
        scope.activeOrgUnitId() == null
            ? scope.memberOrgUnitIds()
            : Set.of(scope.activeOrgUnitId());
    return new ScopePredicate(
        false,
        null,
        candidates.stream()
            .filter(accessGateService::canActAsOfficerIn)
            .collect(Collectors.toSet()));
  }
}
