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

package de.greluc.krt.profit.basetool.backend.joborder.api;

import de.greluc.krt.profit.basetool.backend.kernel.SquadronReferenceDto;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Common job order projection, with stock lines and fulfillment records for the applicable kind.
 *
 * @param id job order primary key
 * @param displayId human-readable sequential id
 * @param responsibleOrgUnit processing org unit (slim reference)
 * @param requestingOrgUnit customer org unit the order is placed for (slim reference)
 * @param handle contact handle
 * @param comment optional free-text note
 * @param priority queue priority ({@code null} when terminal)
 * @param status lifecycle status
 * @param type exclusive order kind
 * @param countBlueprintsWithVariants whether the blueprint-coverage view counts cosmetic variants
 *     ({@code ITEM} orders only)
 * @param materials material lines ({@code MATERIAL} orders)
 * @param items ordered finished-item lines ({@code ITEM} orders)
 * @param aggregatedMaterials derived material requirements grouped by material and quality ({@code
 *     ITEM} orders)
 * @param assignees assignees, each with note and edge version
 * @param handovers material-handover events ({@code MATERIAL} orders)
 * @param itemHandovers item-handover events ({@code ITEM} orders)
 * @param createdAt creation instant (UTC)
 * @param version optimistic-lock version
 * @param canEdit whether the caller may edit the order, role and scope (REQ-SEC-047)
 * @param canManageAssignees whether the caller may change other users' assignee entries, a
 *     Logistician of the order's unit (REQ-ORDERS-014); {@code null} where it is not resolved
 * @param canSeeBlueprintOwners whether the caller may read the order's blueprint coverage
 *     (REQ-ORDERS-016); resolved only by the single-order read, {@code null} elsewhere
 * @param responsibilityInvalid whether only reading and valid responsibility transfer are allowed
 * @param originalProfitBoundaryUnknown whether the original Profit boundary is unverifiable
 * @param canTransferResponsibility whether current-unit recovery authority permits a transfer
 * @param canEditAsRequester whether the current requesting-unit writer may edit requested need
 * @param canCancel whether the caller may cancel active work
 * @param canReopen whether the caller may reopen this cancellation
 * @param lifecycleVersion the observed lifecycle revision
 * @param responsibilityVersion the observed responsibility revision
 * @param commentVersion the observed comment revision, independent of the contact's
 * @param createdClient the display name of the connected application the order was created through,
 *     its client id once the registry no longer holds it, or {@code null} for an order created in
 *     the Basetool (REQ-ORDERS-078)
 * @param commentClient the display name of the connected application the comment was last written
 *     through, named as {@code createdClient}, or {@code null} while its last write came from the
 *     Basetool (REQ-ORDERS-078)
 */
public record JobOrderDto(
    UUID id,
    Integer displayId,
    SquadronReferenceDto responsibleOrgUnit,
    SquadronReferenceDto requestingOrgUnit,
    String handle,
    String comment,
    Integer priority,
    JobOrderStatus status,
    JobOrderType type,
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
   * Returns a copy of this DTO with the assignee rows replaced.
   *
   * @param value the replacement assignee rows
   * @return a copy differing only in {@code assignees}
   */
  @NotNull
  public JobOrderDto withAssignees(List<JobOrderAssigneeDto> value) {
    return new JobOrderDto(
        id,
        displayId,
        responsibleOrgUnit,
        requestingOrgUnit,
        handle,
        comment,
        priority,
        status,
        type,
        countBlueprintsWithVariants,
        materials,
        items,
        aggregatedMaterials,
        value,
        handovers,
        itemHandovers,
        createdAt,
        version,
        canEdit,
        canManageAssignees,
        canSeeBlueprintOwners,
        responsibilityInvalid,
        originalProfitBoundaryUnknown,
        canTransferResponsibility,
        canEditAsRequester,
        canCancel,
        canReopen,
        lifecycleVersion,
        responsibilityVersion,
        commentVersion,
        createdClient,
        commentClient);
  }

  /**
   * Returns a copy of this DTO with the {@link #canManageAssignees()} flag replaced.
   *
   * @param value the caller's assignee-management flag
   * @return a copy differing only in {@code canManageAssignees}
   */
  @NotNull
  public JobOrderDto withCanManageAssignees(Boolean value) {
    return withDetailFlags(value, canSeeBlueprintOwners);
  }

  /**
   * Returns a copy of this DTO with the two flags only the single-order read resolves replaced.
   *
   * @param manageAssignees the caller's assignee-management flag
   * @param seeBlueprintOwners whether the caller may read the order's blueprint coverage
   * @return a copy differing only in {@link #canManageAssignees()} and {@link
   *     #canSeeBlueprintOwners()}
   */
  @NotNull
  public JobOrderDto withDetailFlags(Boolean manageAssignees, Boolean seeBlueprintOwners) {
    return new JobOrderDto(
        id,
        displayId,
        responsibleOrgUnit,
        requestingOrgUnit,
        handle,
        comment,
        priority,
        status,
        type,
        countBlueprintsWithVariants,
        materials,
        items,
        aggregatedMaterials,
        assignees,
        handovers,
        itemHandovers,
        createdAt,
        version,
        canEdit,
        manageAssignees,
        seeBlueprintOwners,
        responsibilityInvalid,
        originalProfitBoundaryUnknown,
        canTransferResponsibility,
        canEditAsRequester,
        canCancel,
        canReopen,
        lifecycleVersion,
        responsibilityVersion,
        commentVersion,
        createdClient,
        commentClient);
  }
}
