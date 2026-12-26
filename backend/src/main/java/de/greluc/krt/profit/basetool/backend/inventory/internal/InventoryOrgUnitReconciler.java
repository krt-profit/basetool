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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.InventoryAuditEventType;
import de.greluc.krt.profit.basetool.backend.orgunit.api.FirstMembershipObserver;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the {@code owning_org_unit} stamp of a user's shared inventory in line with their org-unit
 * membership.
 *
 * <ul>
 *   <li>First membership gained: ownerless shared rows adopt that org unit.
 *   <li>Last membership lost: org-stamped shared rows fall back to {@code NULL}.
 * </ul>
 *
 * <p>Rows are only re-stamped, never merged; private stock is never touched. A re-stamp that
 * changed a row tells the open Lager pages and starmaps once. Every method requires an open
 * transaction ({@link Propagation#MANDATORY}) from the org-unit membership service.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryOrgUnitReconciler implements FirstMembershipObserver {

  private final InventoryOrderWrites orderWrites;

  private final InventoryItemRepository inventoryItemRepository;
  private final AuditRecorder auditRecorder;
  private final LagerLiveSync liveSync;

  /**
   * Moves the user's ownerless shared inventory into their first org unit so it appears in its
   * Lager view.
   *
   * @param userId the owner whose shared inventory to promote; never {@code null}
   * @param firstOrgUnit the org unit the user just joined; never {@code null}
   */
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void onUserGainedFirstOrgUnit(@NotNull UUID userId, @NotNull OrgUnit firstOrgUnit) {
    orderWrites.lockEligibility();
    int restamped = restamp(userId, firstOrgUnit, false);
    if (restamped > 0) {
      auditRecorder.record(
          InventoryAuditEventType.INVENTORY_ORG_RESTAMPED,
          null,
          null,
          userId,
          AuditDetails.of("trigger", "GAINED_FIRST")
              .with("orgUnit", firstOrgUnit.getId())
              .with("rows", restamped));
      liveSync.stockChanged();
    }
  }

  /**
   * Resets the user's org-stamped shared inventory to ownerless ({@code owning_org_unit = NULL}),
   * visible only to the owner.
   *
   * @param userId the owner whose shared inventory to demote; never {@code null}
   */
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void onUserLostLastOrgUnit(@NotNull UUID userId) {
    orderWrites.lockEligibility();
    int restamped = restamp(userId, null, true);
    if (restamped > 0) {
      auditRecorder.record(
          InventoryAuditEventType.INVENTORY_ORG_RESTAMPED,
          null,
          null,
          userId,
          AuditDetails.of("trigger", "LOST_LAST").with("orgUnit", "NULL").with("rows", restamped));
      liveSync.stockChanged();
    }
  }

  /**
   * Re-stamps the user's non-personal inventory in place via dirty checking, without merging rows.
   *
   * @param userId the owner whose inventory to reconcile
   * @param newOrgForOwnerlessRows the org unit for {@code NULL}-org rows (ignored when demoting)
   * @param demoteAllToNull {@code true} to clear every org stamp, {@code false} to promote only
   *     {@code NULL}-org rows
   * @return the number of rows re-stamped
   */
  private int restamp(
      UUID userId, @Nullable OrgUnit newOrgForOwnerlessRows, boolean demoteAllToNull) {
    List<InventoryItem> rows =
        inventoryItemRepository.findByUserIdAndPersonalFalse(userId).stream()
            .filter(row ->
                demoteAllToNull ? row.getOwningOrgUnit() != null : row.getOwningOrgUnit() == null)
            .toList();
    if (rows.isEmpty()) {
      return 0;
    }

    List<UUID> rowIds = rows.stream().map(InventoryItem::getId).toList();
    orderWrites.prepareWrites(rowIds, List.of(), List.of());
    for (InventoryItem row : rows) {
      row.setOwningOrgUnit(demoteAllToNull ? null : newOrgForOwnerlessRows);
    }
    orderWrites.assertRows(rowIds);
    log.info(
        "Reconciled inventory org stamp for user {}: {} row(s) re-stamped", userId, rows.size());
    return rows.size();
  }
}
