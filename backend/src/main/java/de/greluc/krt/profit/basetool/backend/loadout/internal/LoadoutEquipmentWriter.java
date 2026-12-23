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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.LoadoutAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshness;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshnessReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes a judged change of a loadout's equipment: raises its counter, stamps the Build and records
 * one audit row (REQ-LOADOUT-013, REQ-LOADOUT-015, REQ-LOADOUT-045).
 */
@Component
@RequiredArgsConstructor
class LoadoutEquipmentWriter {

  private final LoadoutRepository loadouts;
  private final GameItemRepository items;
  private final LoadoutEquipmentStore store;
  private final CatalogueFreshnessReader catalogueFreshness;
  private final AuditRecorder auditRecorder;

  /**
   * Writes a change that is not empty.
   *
   * @param userId the member's {@code app_user.id}
   * @param ship the locked ship
   * @param loadoutId the loadout
   * @param seen the counter the caller last saw
   * @param change the judged change
   * @return what the loadout sets now
   * @throws ObjectOptimisticLockingFailureException when the counter is stale, or a merge retired
   *     an item the change names
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull LoadoutEquipmentDto write(
      @NotNull UUID userId,
      @NotNull Ship ship,
      @NotNull UUID loadoutId,
      long seen,
      @NotNull LoadoutEquipmentChange change) {
    String shipTypeName = ship.getShipType().getName();
    String build =
        catalogueFreshness.latestApplied().map(CatalogueFreshness::buildVersion).orElse(null);
    if (!holdItems(change.writtenItems())
        || loadouts.changeEquipmentIfVersionMatches(
                loadoutId, change.paintItemId(), build, seen, Instant.now())
            == 0) {
      throw new ObjectOptimisticLockingFailureException(Loadout.class, loadoutId);
    }
    store.write(loadoutId, change);
    Loadout saved =
        Entities.require(loadouts.findById(loadoutId), LoadoutService.LOADOUT_NOT_FOUND);
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_EQUIPMENT_CHANGED,
        loadoutId,
        shipTypeName,
        userId,
        change.auditDetails(saved.getEquipmentVersion()));
    return LoadoutEquipmentDto.of(saved, store.of(saved));
  }

  /**
   * Holds the items a change names against a merge, before the loadout's row is locked.
   *
   * @param named the items
   * @return {@code false} when a merge retired one of them since the change was judged
   */
  private boolean holdItems(@NotNull Set<UUID> named) {
    return named.isEmpty() || items.holdAgainstMerge(named).size() == named.size();
  }
}
