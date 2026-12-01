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

package de.greluc.krt.profit.basetool.frontend.joborder.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import de.greluc.krt.profit.basetool.frontend.kernel.model.SquadronReferenceDto;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code JobOrderDto}: {@code MATERIAL} orders fill {@code
 * materials} and {@code handovers}; {@code ITEM} orders fill {@code items}, {@code
 * aggregatedMaterials} and {@code itemHandovers}. The other kind's lists are empty. {@code
 * createdClient} and {@code commentClient} name the connected application the order was created
 * through and the one its comment was last written through, or are {@code null} for the Basetool
 * (REQ-ORDERS-078).
 */
@DtoMirror
public record JobOrderDto(
    UUID id,
    Integer displayId,
    SquadronReferenceDto responsibleOrgUnit,
    SquadronReferenceDto requestingOrgUnit,
    String handle,
    String comment,
    Integer priority,
    @BackendEnumAsString String status,
    @BackendEnumAsString String type,
    boolean countBlueprintsWithVariants,
    List<JobOrderMaterialDto> materials,
    List<JobOrderItemDto> items,
    List<AggregatedMaterialDto> aggregatedMaterials,
    List<JobOrderAssigneeDto> assignees,
    List<JobOrderHandoverDto> handovers,
    List<JobOrderItemHandoverDto> itemHandovers,
    Instant createdAt,
    Long version,
    Boolean canEdit,
    Boolean canManageAssignees,
    Boolean canSeeBlueprintOwners,
    boolean responsibilityInvalid,
    boolean originalProfitBoundaryUnknown,
    Boolean canTransferResponsibility,
    Boolean canEditAsRequester,
    Boolean canCancel,
    Boolean canReopen,
    Long lifecycleVersion,
    Long responsibilityVersion,
    Long commentVersion,
    @Nullable String createdClient,
    @Nullable String commentClient) {

  /**
   * Whether the backend lets the caller edit this order: its {@code canEdit} row flag, which is
   * {@code false} for a caller who reads the order only through an assignee entry (REQ-ORDERS-047).
   *
   * @return {@code true} iff {@code canEdit} is {@code true}
   */
  public boolean callerMayEdit() {
    return !responsibilityInvalid && Boolean.TRUE.equals(canEdit);
  }

  /**
   * Whether the caller can use the processing editor before the first item handover.
   *
   * @return true when processing authority and the handover bound both allow the edit
   */
  public boolean callerMayUseItemProcessingEditor() {
    return callerMayEdit() && (itemHandovers == null || itemHandovers.isEmpty());
  }

  /**
   * Whether the backend permits the caller's restricted requesting-unit edit.
   *
   * @return true only for an explicitly permitted requester edit with valid responsibility
   */
  public boolean callerMayEditAsRequester() {
    return !responsibilityInvalid && Boolean.TRUE.equals(canEditAsRequester);
  }

  /**
   * Whether the backend lets the caller change other users' assignee entries: its {@code
   * canManageAssignees} flag, held only by a Logistician of the order's unit (REQ-ORDERS-014).
   *
   * @return {@code true} iff {@code canManageAssignees} is {@code true}
   */
  public boolean callerMayManageAssignees() {
    return !responsibilityInvalid && Boolean.TRUE.equals(canManageAssignees);
  }

  /**
   * Whether the backend lets the caller read the order's blueprint coverage: its {@code
   * canSeeBlueprintOwners} flag, held by members of the responsible unit (REQ-ORDERS-016).
   *
   * @return {@code true} iff {@code canSeeBlueprintOwners} is {@code true}
   */
  public boolean callerMaySeeBlueprintOwners() {
    return Boolean.TRUE.equals(canSeeBlueprintOwners);
  }
}
