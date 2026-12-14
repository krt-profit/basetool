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

package de.greluc.krt.profit.basetool.frontend.inventory.web;

import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryAllocationInput;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryForm;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemBatchCreateDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemCreateDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.MaterialProvisionSelection;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.validation.BindingResult;

/**
 * The rules of the Lager booking form and its mapping to the backend's booking requests: a booking
 * of one entry goes through the single create with its allocations, a booking of several entries
 * books them together without any (REQ-INV-027, REQ-INV-029, REQ-INV-073).
 */
final class InventoryBookInForms {

  /** Problem code of a booking of several entries that carries an allocation (REQ-INV-073). */
  static final String CODE_ALLOCATION_SINGLE_ENTRY = "INVENTORY_ALLOCATION_SINGLE_ENTRY";

  /** Message key of {@link #CODE_ALLOCATION_SINGLE_ENTRY} on the classic form path. */
  static final String MESSAGE_ALLOCATION_SINGLE_ENTRY = "error.inventory.allocation.singleEntry";

  /** The extension property of a backend refusal that names the refused entry's position. */
  static final String ENTRY_PROPERTY = "entry";

  private InventoryBookInForms() {}

  /**
   * Whether the booking carries more than one entry.
   *
   * @param form the bound booking form
   * @return {@code true} for a booking of several entries
   */
  static boolean isSeveral(@NotNull InventoryForm form) {
    return form.getEntries().size() > 1;
  }

  /**
   * Validates the catalog mode of every entry (REQ-INV-029): exactly one of {@code materialId} and
   * {@code gameItemId} is set, and material mode requires a {@code quality}.
   *
   * @param form the bound booking form
   * @param bindingResult the binding result the violations are recorded on
   */
  static void validateCatalogModes(@NotNull InventoryForm form, BindingResult bindingResult) {
    List<InventoryForm.Entry> entries = form.getEntries();
    for (int index = 0; index < entries.size(); index++) {
      InventoryForm.Entry entry = entries.get(index);
      String path = "entries[" + index + "].";
      boolean material = entry.getMaterialId() != null;
      boolean item = entry.getGameItemId() != null;
      if (material == item) {
        bindingResult.rejectValue(
            path + (item ? "gameItemId" : "materialId"),
            "error.inventory.catalog.required",
            "Bitte genau ein Material oder ein Item auswählen.");
      } else if (material && entry.getQuality() == null) {
        bindingResult.rejectValue(
            path + "quality", "error.inventory.quality.required", "Bitte eine Qualität angeben.");
      }
    }
  }

  /**
   * Whether a booking of several entries carries an allocation, which only a booking of one entry
   * may (REQ-INV-073).
   *
   * @param form the bound booking form
   * @return {@code true} when the booking has several entries and names an order or mission
   */
  static boolean allocatesSeveral(@NotNull InventoryForm form) {
    return isSeveral(form)
        && (form.getJobOrderId() != null
            || form.getMissionId() != null
            || hasTarget(form.getJobOrderAllocations())
            || hasTarget(form.getMissionAllocations()));
  }

  /**
   * Whether the booking marks its entry personal while carrying any job-order or mission
   * assignment, including split earmarks (REQ-INV-027).
   *
   * @param form the bound booking form
   * @return {@code true} when the entry is personal and carries at least one assignment
   */
  static boolean personalWithAssignment(@NotNull InventoryForm form) {
    if (!Boolean.TRUE.equals(form.getPersonal())) {
      return false;
    }
    Double amount = form.getEntries().getFirst().getAmount();
    return form.getJobOrderId() != null
        || form.getMissionId() != null
        || !toAllocationInputs(form.getJobOrderAllocations(), amount).isEmpty()
        || !toAllocationInputs(form.getMissionAllocations(), amount).isEmpty();
  }

  /**
   * Names the allocation dimension of the booking that targets several orders or missions while
   * leaving one of their amounts blank (REQ-INV-027); item mode sends no missions and is not
   * checked for them.
   *
   * @param form the bound booking form
   * @return {@code jobOrderAllocations} or {@code missionAllocations}, or {@code null} when every
   *     dimension is unambiguous
   */
  @Nullable
  static String blankAllocationAmountField(@NotNull InventoryForm form) {
    if (hasBlankAmountAmongSeveral(form.getJobOrderAllocations())) {
      return "jobOrderAllocations";
    }
    if (form.getEntries().getFirst().getGameItemId() == null
        && hasBlankAmountAmongSeveral(form.getMissionAllocations())) {
      return "missionAllocations";
    }
    return null;
  }

  /**
   * Maps a booking of one entry to the backend's single create, with its allocations.
   *
   * @param form the validated booking form
   * @return the backend create payload
   */
  @NotNull
  static InventoryItemCreateDto single(@NotNull InventoryForm form) {
    return request(form, form.getEntries().getFirst(), true);
  }

  /**
   * Maps a booking of several entries to the backend's batch create, every entry without
   * allocations.
   *
   * @param form the validated booking form
   * @return the backend batch payload, the entries in the order of the form
   */
  @NotNull
  static InventoryItemBatchCreateDto batch(@NotNull InventoryForm form) {
    return new InventoryItemBatchCreateDto(
        form.getEntries().stream().map(entry -> request(form, entry, false)).toList());
  }

  /**
   * Maps one entry and the fields the booking shares to a backend create payload, clearing the
   * fields of the inactive catalog mode; item mode sends no quality, mission or merge opt-in.
   *
   * @param form the validated booking form
   * @param entry the entry
   * @param allocated whether the booking's orders and missions go with the entry
   * @return the backend create payload
   */
  @NotNull
  private static InventoryItemCreateDto request(
      @NotNull InventoryForm form, @NotNull InventoryForm.Entry entry, boolean allocated) {
    boolean itemMode = entry.getGameItemId() != null;
    Double amount = entry.getAmount();
    return new InventoryItemCreateDto(
        Boolean.TRUE.equals(form.getIsGlobal()) ? form.getUserId() : null,
        itemMode ? null : entry.getMaterialId(),
        itemMode ? entry.getGameItemId() : null,
        entry.getLocationId(),
        itemMode ? null : entry.getQuality(),
        amount,
        form.getPersonal(),
        Boolean.TRUE.equals(form.getStolen()),
        allocated && !itemMode ? form.getMissionId() : null,
        allocated ? form.getJobOrderId() : null,
        form.getOwningOrgUnitId(),
        itemMode ? Boolean.FALSE : form.getMergeStock(),
        allocated ? toAllocationInputs(form.getJobOrderAllocations(), amount) : List.of(),
        allocated && !itemMode
            ? toAllocationInputs(form.getMissionAllocations(), amount)
            : List.of());
  }

  /**
   * Whether any allocation row names a target.
   *
   * @param rows the bound allocation rows; may be {@code null}
   * @return {@code true} when a row has a target
   */
  private static boolean hasTarget(@Nullable List<InventoryForm.AllocationRow> rows) {
    return rows != null && rows.stream().anyMatch(row -> row != null && row.getTargetId() != null);
  }

  /**
   * Whether a dimension names two or more targets and leaves at least one of their amounts blank.
   *
   * @param rows the bound allocation rows; may be {@code null}
   * @return {@code true} when the split is ambiguous
   */
  private static boolean hasBlankAmountAmongSeveral(
      @Nullable List<InventoryForm.AllocationRow> rows) {
    if (rows == null) {
      return false;
    }
    List<InventoryForm.AllocationRow> targeted =
        rows.stream().filter(row -> row != null && row.getTargetId() != null).toList();
    return targeted.size() > 1 && targeted.stream().anyMatch(row -> row.getAmount() == null);
  }

  /**
   * Retains only the explicit contribution identity and version selected in the ordinary action.
   *
   * @param row the bound allocation row
   * @return its observed provision selection, or null for unattributed stock
   */
  @Nullable
  private static MaterialProvisionSelection provisionSelection(
      @NotNull InventoryForm.AllocationRow row) {
    return row.getProvisionClaimId() == null
        ? null
        : new MaterialProvisionSelection(row.getProvisionClaimId(), row.getProvisionClaimVersion());
  }

  /**
   * Maps the booking's split-at-check-in rows to backend allocation inputs (REQ-INV-027), dropping
   * rows without a target or amount.
   *
   * <p>When a dimension names exactly one target with a blank amount, the whole entry amount is
   * earmarked to it.
   *
   * @param rows the bound allocation rows; may be {@code null}
   * @param entryAmount the amount being booked in, used for the single-target shorthand; may be
   *     {@code null}
   * @return the resolved allocation inputs; never {@code null}
   */
  @NotNull
  private static List<InventoryAllocationInput> toAllocationInputs(
      @Nullable List<InventoryForm.AllocationRow> rows, @Nullable Double entryAmount) {
    if (rows == null) {
      return List.of();
    }
    List<InventoryForm.AllocationRow> targeted =
        rows.stream().filter(row -> row != null && row.getTargetId() != null).toList();
    if (targeted.size() == 1 && targeted.getFirst().getAmount() == null) {
      if (entryAmount == null || entryAmount <= 0d) {
        return List.of();
      }
      return List.of(
          new InventoryAllocationInput(
              targeted.getFirst().getTargetId(),
              entryAmount,
              provisionSelection(targeted.getFirst())));
    }
    return targeted.stream()
        .filter(row -> row.getAmount() != null)
        .map(row ->
            new InventoryAllocationInput(
                row.getTargetId(), row.getAmount(), provisionSelection(row)))
        .toList();
  }
}
