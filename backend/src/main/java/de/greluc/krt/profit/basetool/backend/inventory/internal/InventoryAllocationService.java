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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.inventory.api.EarmarkTargets;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryItemDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.JobOrderEarmark;
import de.greluc.krt.profit.basetool.backend.inventory.api.MissionEarmark;
import de.greluc.krt.profit.basetool.backend.inventory.api.OverAllocationException;
import de.greluc.krt.profit.basetool.backend.inventory.api.PoolEntryCommands;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.kernel.ScuAmounts;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The job-order and mission earmarks of Lager entries (REQ-INV-027): the check-in earmarks of a new
 * entry, the earmark writes of the web and of a pool, and the earmark targets' audit references.
 *
 * <p>Every public write carries its own {@code @Transactional}; a web write's read-write
 * transaction opens in {@link InventoryItemService}, and the write here joins it.
 */
@Service
@RequiredArgsConstructor
public class InventoryAllocationService {

  /**
   * Epsilon for the over-allocation comparison. Both an entry's amount and every slice amount are
   * SCU-rounded to three decimals at the persistence boundary, so a proposed Σ that lands a hair
   * over the entry's amount purely through {@code double} noise (rather than a real
   * over-allocation) is tolerated; anything beyond this margin is a genuine 422.
   */
  private static final double OVER_ALLOCATION_EPSILON = 1e-6;

  private final InventoryOrderWrites orderWrites;
  private final InventoryItemRepository inventoryItemRepository;
  private final InventoryEarmarkLookup earmarkTargets;
  private final InventoryItemMapper inventoryItemMapper;
  private final EarmarkTargets.JobOrders jobOrders;
  private final AuditRecorder auditRecorder;
  private final InventoryProvisionRecorder provisionRecorder;

  /**
   * Adds the check-in earmarks of a new entry (REQ-INV-027): each target at most once, whole units
   * on a whole-unit entry, a job order that needs the entry's material or game item and a mission
   * the caller may earmark to; together the earmarks must fit the entry's amount.
   *
   * @param item the new, unsaved entry with its catalogue item and amount set
   * @param jobAllocations the job-order earmarks to add
   * @param missionAllocations the mission earmarks to add
   * @throws NotFoundException when a job order or mission is unknown
   * @throws BadRequestException when a target repeats, an amount is fractional on a whole-unit
   *     entry, a mission earmark selects a provision, or a job order does not need the entry's
   *     material or game item
   * @throws OverAllocationException when the earmarks exceed the entry's amount
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void addInitialAllocations(
      @NotNull InventoryItem item,
      @NotNull List<InventoryAllocationInput> jobAllocations,
      @NotNull List<InventoryAllocationInput> missionAllocations) {
    boolean wholeUnits = item.countsWholeUnits();
    boolean itemRow = item.getGameItem() != null;
    Set<UUID> seenOrders = new HashSet<>();
    for (InventoryAllocationInput allocation : jobAllocations) {
      if (!seenOrders.add(allocation.targetId())) {
        throw new BadRequestException("A job order may be assigned at most once at check-in");
      }
      requireWholeUnits(wholeUnits, itemRow, allocation.amount());
      assertRequiredByJobOrder(item, allocation.targetId());
      InventoryAllocations.addJobOrder(
          item,
          allocation.targetId(),
          ScuAmounts.roundToScuScale(allocation.amount().doubleValue()),
          false);
    }
    Set<UUID> seenMissions = new HashSet<>();
    provisionRecorder.assertUnattributed(missionAllocations);
    for (InventoryAllocationInput allocation : missionAllocations) {
      if (!seenMissions.add(allocation.targetId())) {
        throw new BadRequestException("A mission may be assigned at most once at check-in");
      }
      requireWholeUnits(wholeUnits, itemRow, allocation.amount());
      Entities.require(
          Optional.ofNullable(earmarkTargets.missionForAllocation(allocation.targetId())),
          "Mission not found");
      InventoryAllocations.addMission(
          item,
          allocation.targetId(),
          ScuAmounts.roundToScuScale(allocation.amount().doubleValue()));
    }
    if (!InventoryAllocations.fits(item)) {
      throw new OverAllocationException();
    }
  }

  /**
   * Earmarks part of a non-personal entry to a job order or mission (REQ-INV-027).
   *
   * <p>Each target may be allocated once, and a dimension's total must not exceed the entry's
   * amount. Bumps the entry's {@code @Version}.
   *
   * @param id the inventory entry id
   * @param dto dimension, target, amount and echoed entry version
   * @param currentUserId the authenticated caller
   * @param isLogistician whether the caller is a logistician or above
   * @return the updated entry with its new version
   * @throws NotFoundException when the entry, job order or mission is unknown
   * @throws AccessDeniedException when the caller neither owns the entry nor is a logistician
   * @throws BadRequestException when the entry is personal, the material is not required, the
   *     amount is invalid, or the target is already allocated
   * @throws OverAllocationException when the dimension total would exceed the entry's amount
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the echoed version
   *     is stale
   */
  @Transactional
  public InventoryItemDto addAllocation(
      UUID id, InventoryAllocationWriteDto dto, UUID currentUserId, boolean isLogistician) {
    orderWrites.lockEligibility();
    orderWrites.lockAllocation(
        id, dto.field() == InventoryAllocationDimension.JOB_ORDER ? dto.targetId() : null);
    InventoryItem item = loadForAllocationWrite(id, dto, currentUserId, isLogistician);
    addAllocationTo(item, dto);
    orderWrites.assertRow(item);
    return mapWithForcedVersion(inventoryItemRepository.saveAndFlush(item));
  }

  /**
   * Writes one earmark of a shared entry of a pool, already locked and checked by the caller, with
   * the rules and the audit of {@link #addAllocation}, {@link #changeAllocation} and {@link
   * #removeAllocation} (REQ-INV-027, REQ-XCH-045). The entry's {@code @Version} advances once, at
   * the flush, so a later write of the same transaction can echo it.
   *
   * @param item the managed, locked entry
   * @param dto dimension, target and amount; the version is not checked here
   * @param change whether the earmark is added, changed or removed
   * @throws NotFoundException when the target or, for a change or removal, the earmark is unknown
   * @throws BadRequestException when the entry is personal, the target does not fit the entry or
   *     the amount is invalid
   * @throws OverAllocationException when the dimension total would exceed the entry's amount
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void writeAllocationForPool(
      @NotNull InventoryItem item,
      @NotNull InventoryAllocationWriteDto dto,
      @NotNull PoolEntryCommands.EarmarkChange change) {
    orderWrites.lockEligibility();
    switch (change) {
      case ADD -> addAllocationTo(item, dto);
      case CHANGE -> changeAllocationOf(item, dto);
      case REMOVE -> removeAllocationFrom(item, dto);
      case null -> throw new NullPointerException("earmark change");
    }
    item.setUpdatedAt(Instant.now());
    orderWrites.assertRow(item);
    inventoryItemRepository.saveAndFlush(item);
  }

  /**
   * Changes the amount of an existing allocation slice (REQ-INV-027); the dimension total must stay
   * within the entry's amount. Bumps the entry's {@code @Version}.
   *
   * @param id the inventory entry id
   * @param dto dimension, target, new amount and echoed entry version
   * @param currentUserId the authenticated caller
   * @param isLogistician whether the caller is a logistician or above
   * @return the updated entry
   * @throws NotFoundException when the entry or the target slice is unknown
   * @throws AccessDeniedException when the caller neither owns the entry nor is a logistician
   * @throws BadRequestException when the entry is personal or the amount is invalid
   * @throws OverAllocationException when the dimension total would exceed the entry's amount
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the echoed version
   *     is stale
   */
  @Transactional
  public InventoryItemDto changeAllocation(
      UUID id, InventoryAllocationWriteDto dto, UUID currentUserId, boolean isLogistician) {
    orderWrites.lockEligibility();
    orderWrites.lockAllocation(
        id, dto.field() == InventoryAllocationDimension.JOB_ORDER ? dto.targetId() : null);
    InventoryItem item = loadForAllocationWrite(id, dto, currentUserId, isLogistician);
    changeAllocationOf(item, dto);
    orderWrites.assertRow(item);
    return mapWithForcedVersion(inventoryItemRepository.saveAndFlush(item));
  }

  /**
   * Removes an allocation slice, returning its amount to the unallocated remainder (REQ-INV-027).
   * Bumps the entry's {@code @Version}.
   *
   * @param id the inventory entry id
   * @param dto dimension, target and echoed entry version; amount is ignored
   * @param currentUserId the authenticated caller
   * @param isLogistician whether the caller is a logistician or above
   * @return the updated entry
   * @throws NotFoundException when the entry or the target slice is unknown
   * @throws AccessDeniedException when the caller neither owns the entry nor is a logistician
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the echoed version
   *     is stale
   */
  @Transactional
  public InventoryItemDto removeAllocation(
      UUID id, InventoryAllocationWriteDto dto, UUID currentUserId, boolean isLogistician) {
    orderWrites.lockEligibility();
    orderWrites.lockAllocation(
        id, dto.field() == InventoryAllocationDimension.JOB_ORDER ? dto.targetId() : null);
    InventoryItem item = loadForAllocationWrite(id, dto, currentUserId, isLogistician);
    removeAllocationFrom(item, dto);
    orderWrites.assertRow(item);
    return mapWithForcedVersion(inventoryItemRepository.saveAndFlush(item));
  }

  /**
   * Looks up the running number of a job order the Lager's stock is earmarked to.
   *
   * @param jobOrderId the job order
   * @return its running number, or {@code null} when it is unknown or not assigned
   */
  @Nullable
  Integer jobOrderDisplayIdOf(UUID jobOrderId) {
    JobOrderEarmark jobOrder = earmarkTargets.jobOrder(jobOrderId);
    return jobOrder == null ? null : jobOrder.displayId();
  }

  /**
   * Looks up the name of a mission the Lager's stock is earmarked to.
   *
   * @param missionId the mission
   * @return its name, or {@code null} when it is unknown or unnamed
   */
  @Nullable
  String missionNameOf(UUID missionId) {
    MissionEarmark mission = earmarkTargets.mission(missionId);
    return mission == null ? null : mission.name();
  }

  /**
   * Adds an earmark slice to a loaded entry and records its audit event.
   *
   * @param item the managed entry
   * @param dto dimension, target and amount
   * @throws NotFoundException when the job order or mission is unknown
   * @throws BadRequestException when the entry is personal, the material is not required, the
   *     amount is invalid, or the target is already allocated
   * @throws OverAllocationException when the dimension total would exceed the entry's amount
   */
  private void addAllocationTo(
      @NotNull InventoryItem item, @NotNull InventoryAllocationWriteDto dto) {
    assertNotPersonal(item);
    provisionRecorder.validateDimension(dto);
    double amount = requireWriteAmount(dto, item);
    orderWrites.assertRow(item);
    if (dto.field() == InventoryAllocationDimension.JOB_ORDER) {
      orderWrites.assertOrders(List.of(dto.targetId()));
    }
    switch (dto.field()) {
      case JOB_ORDER -> {
        orderWrites.lockEarmarkTargets(List.of(dto.targetId()));
        assertRequiredByJobOrder(item, dto.targetId());
        if (findJobOrderSlice(item, dto.targetId()) != null) {
          throw new BadRequestException("error.inventory.allocation.duplicate.jobOrder");
        }
        assertFits(sumJobOrderAllocated(item, null) + amount, item.getAmount());
        InventoryJobOrderAllocation slice = new InventoryJobOrderAllocation();
        slice.setInventoryItem(item);
        slice.setJobOrderId(dto.targetId());
        slice.setAmount(amount);
        item.addJobOrderAllocation(slice);
        provisionRecorder.record(item, dto.targetId(), dto.provision(), amount);
        recordAllocation(
            InventoryAuditEventType.INVENTORY_ALLOCATION_ADDED,
            item,
            dto.field(),
            "#" + jobOrderDisplayIdOf(dto.targetId()),
            amount);
      }
      case MISSION -> {
        assertMissionDimensionAllowed(item);
        final MissionEarmark mission =
            Entities.require(
                Optional.ofNullable(earmarkTargets.missionForAllocation(dto.targetId())),
                "Mission not found");
        if (findMissionSlice(item, dto.targetId()) != null) {
          throw new BadRequestException("error.inventory.allocation.duplicate.mission");
        }
        assertFits(sumMissionAllocated(item, null) + amount, item.getAmount());
        InventoryMissionAllocation slice = new InventoryMissionAllocation();
        slice.setInventoryItem(item);
        slice.setMissionId(dto.targetId());
        slice.setAmount(amount);
        item.addMissionAllocation(slice);
        recordAllocation(
            InventoryAuditEventType.INVENTORY_ALLOCATION_ADDED,
            item,
            dto.field(),
            mission.name(),
            amount);
      }
      case null -> throw new NullPointerException("allocation dimension");
    }
  }

  /**
   * Sets the amount of an earmark slice of a loaded entry and records its audit event.
   *
   * @param item the managed entry
   * @param dto dimension, target and new amount
   * @throws NotFoundException when the target slice is unknown
   * @throws BadRequestException when the entry is personal or the amount is invalid
   * @throws OverAllocationException when the dimension total would exceed the entry's amount
   */
  private void changeAllocationOf(
      @NotNull InventoryItem item, @NotNull InventoryAllocationWriteDto dto) {
    assertNotPersonal(item);
    provisionRecorder.validateDimension(dto);
    double amount = requireWriteAmount(dto, item);
    orderWrites.assertRow(item);
    if (dto.field() == InventoryAllocationDimension.JOB_ORDER) {
      orderWrites.assertOrders(List.of(dto.targetId()));
    }
    switch (dto.field()) {
      case JOB_ORDER -> {
        InventoryJobOrderAllocation slice = findJobOrderSlice(item, dto.targetId());
        if (slice == null) {
          throw new NotFoundException("Job-order allocation not found");
        }
        assertFits(sumJobOrderAllocated(item, dto.targetId()) + amount, item.getAmount());
        double previousAmount = slice.getAmount();
        slice.setAmount(amount);
        provisionRecorder.record(
            item, dto.targetId(), dto.provision(), Math.max(0.0, amount - previousAmount));
        recordAllocation(
            InventoryAuditEventType.INVENTORY_ALLOCATION_CHANGED,
            item,
            dto.field(),
            "#" + jobOrderDisplayIdOf(slice.getJobOrderId()),
            amount);
      }
      case MISSION -> {
        assertMissionDimensionAllowed(item);
        InventoryMissionAllocation slice = findMissionSlice(item, dto.targetId());
        if (slice == null) {
          throw new NotFoundException("Mission allocation not found");
        }
        assertFits(sumMissionAllocated(item, dto.targetId()) + amount, item.getAmount());
        double previousAmount = slice.getAmount();
        slice.setAmount(amount);
        provisionRecorder.record(
            item, dto.targetId(), dto.provision(), Math.max(0.0, amount - previousAmount));
        recordAllocation(
            InventoryAuditEventType.INVENTORY_ALLOCATION_CHANGED,
            item,
            dto.field(),
            Objects.requireNonNull(earmarkTargets.mission(slice.getMissionId())).name(),
            amount);
      }
      case null -> throw new NullPointerException("allocation dimension");
    }
  }

  /**
   * Removes an earmark slice of a loaded entry and records its audit event.
   *
   * @param item the managed entry
   * @param dto dimension and target
   * @throws NotFoundException when the target slice is unknown
   */
  private void removeAllocationFrom(
      @NotNull InventoryItem item, @NotNull InventoryAllocationWriteDto dto) {
    if (dto.provision() != null) {
      throw new BadRequestException("orders.claim.provision.only_material_order");
    }
    orderWrites.assertRow(item);
    if (dto.field() == InventoryAllocationDimension.JOB_ORDER) {
      orderWrites.assertOrders(List.of(dto.targetId()));
    }
    switch (dto.field()) {
      case JOB_ORDER -> {
        InventoryJobOrderAllocation slice = findJobOrderSlice(item, dto.targetId());
        if (slice == null) {
          throw new NotFoundException("Job-order allocation not found");
        }
        JobOrderEarmark target = earmarkTargets.jobOrder(slice.getJobOrderId());
        String ref = target != null ? "#" + target.displayId() : "-";
        item.removeJobOrderAllocation(slice);
        recordAllocation(
            InventoryAuditEventType.INVENTORY_ALLOCATION_REMOVED, item, dto.field(), ref, null);
      }
      case MISSION -> {
        InventoryMissionAllocation slice = findMissionSlice(item, dto.targetId());
        if (slice == null) {
          throw new NotFoundException("Mission allocation not found");
        }
        MissionEarmark target = earmarkTargets.mission(slice.getMissionId());
        String ref = target != null ? target.name() : "-";
        item.removeMissionAllocation(slice);
        recordAllocation(
            InventoryAuditEventType.INVENTORY_ALLOCATION_REMOVED, item, dto.field(), ref, null);
      }
      case null -> throw new NullPointerException("allocation dimension");
    }
  }

  /**
   * Maps a just-flushed entry to its DTO with the version it will carry after the commit-time
   * forced increment ({@link InventoryAllocations#forcedNextVersion}), so the client echoes the
   * right value.
   *
   * @param saved the just-flushed entry; never {@code null}
   * @return the entry DTO with the version to echo next
   */
  private InventoryItemDto mapWithForcedVersion(InventoryItem saved) {
    return inventoryItemMapper
        .toDto(saved)
        .withVersion(InventoryAllocations.forcedNextVersion(saved));
  }

  /**
   * Loads an entry under a forced version increment, refuses a caller who neither owns it nor is a
   * logistician, and checks the echoed version, making the entry's {@code @Version} the concurrency
   * token for its allocation slices.
   *
   * @param id the inventory entry id
   * @param dto the write payload carrying the echoed version
   * @param currentUserId the authenticated caller
   * @param isLogistician whether the caller is a logistician or above
   * @return the managed entry
   * @throws NotFoundException when the entry is unknown
   * @throws AccessDeniedException when the caller neither owns the entry nor is a logistician
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the echoed version
   *     is stale
   */
  private InventoryItem loadForAllocationWrite(
      UUID id, InventoryAllocationWriteDto dto, UUID currentUserId, boolean isLogistician) {
    InventoryItem item =
        Entities.require(
            inventoryItemRepository.findByIdForAllocationWrite(id), "Inventory item not found");
    orderWrites.validateRows(List.of(id));
    boolean isOwner = item.getUser() != null && item.getUser().getId().equals(currentUserId);
    if (!isOwner && !isLogistician) {
      throw new AccessDeniedException(
          "You are not allowed to change the allocations of this inventory item");
    }
    OptimisticLock.checkOptionalClient(item.getVersion(), dto.version(), InventoryItem.class, id);
    return item;
  }

  /**
   * Rejects an allocation write on a personal entry, which carries no job-order or mission
   * assignment.
   *
   * @param item the entry being written
   * @throws BadRequestException when the entry is personal
   */
  private void assertNotPersonal(InventoryItem item) {
    if (Boolean.TRUE.equals(item.getPersonal())) {
      throw new BadRequestException("Personal items cannot be assigned to a mission or job order");
    }
  }

  /**
   * Validates an add/change amount (present, positive, whole for a {@code PIECE} material or
   * game-item row) and rounds it to SCU precision.
   *
   * @param dto the write payload
   * @param item the entry, for its catalog kind and quantity type
   * @return the validated, SCU-rounded amount
   * @throws BadRequestException when the amount is missing, non-positive, or fractional for a
   *     whole-unit entry
   */
  private double requireWriteAmount(@NotNull InventoryAllocationWriteDto dto, InventoryItem item) {
    Double raw = dto.amount();
    if (raw == null) {
      throw new BadRequestException("An allocation amount is required");
    }
    if (raw <= 0) {
      throw new BadRequestException("An allocation amount must be positive");
    }
    if (item.countsWholeUnits() && raw % 1 != 0) {
      throw new BadRequestException(
          item.getGameItem() != null
              ? "An item allocation amount must be a whole number"
              : "A PIECE allocation amount must be a whole number");
    }
    return ScuAmounts.roundToScuScale(raw.doubleValue());
  }

  /**
   * Ensures a dimension's proposed total does not exceed the entry's amount, comparing SCU-rounded
   * values.
   *
   * @param proposedSum the dimension's total after the write
   * @param capacity the entry's amount
   * @throws OverAllocationException when {@code proposedSum} exceeds {@code capacity} beyond {@link
   *     #OVER_ALLOCATION_EPSILON}
   */
  private void assertFits(double proposedSum, double capacity) {
    if (ScuAmounts.roundToScuScale(proposedSum) - capacity > OVER_ALLOCATION_EPSILON) {
      throw new OverAllocationException();
    }
  }

  /**
   * Sums the entry's job-order allocations, optionally excluding one target's slice.
   *
   * @param item the entry
   * @param excludeTargetId the job-order id to exclude, or {@code null} to sum all
   * @return the total of the included job-order slices
   */
  private double sumJobOrderAllocated(@NotNull InventoryItem item, @Nullable UUID excludeTargetId) {
    return item.getJobOrderAllocations().stream()
        .filter(a -> a.getJobOrderId() != null)
        .filter(a -> excludeTargetId == null || !excludeTargetId.equals(a.getJobOrderId()))
        .mapToDouble(a -> a.getAmount() == null ? 0.0 : a.getAmount())
        .sum();
  }

  /**
   * Mission counterpart of {@link #sumJobOrderAllocated}.
   *
   * @param item the entry.
   * @param excludeTargetId the mission id whose slice to exclude, or {@code null} to sum all.
   * @return the Σ of the (non-excluded) mission slice amounts.
   */
  private double sumMissionAllocated(@NotNull InventoryItem item, @Nullable UUID excludeTargetId) {
    return item.getMissionAllocations().stream()
        .filter(a -> a.getMissionId() != null)
        .filter(a -> excludeTargetId == null || !excludeTargetId.equals(a.getMissionId()))
        .mapToDouble(a -> a.getAmount() == null ? 0.0 : a.getAmount())
        .sum();
  }

  /**
   * Finds the entry's allocation slice for a job order.
   *
   * @param item the entry
   * @param targetId the job-order id
   * @return the matching slice, or {@code null} when the order is not allocated
   */
  private @Nullable InventoryJobOrderAllocation findJobOrderSlice(
      @NotNull InventoryItem item, UUID targetId) {
    return item.getJobOrderAllocations().stream()
        .filter(a -> targetId.equals(a.getJobOrderId()))
        .findFirst()
        .orElse(null);
  }

  /**
   * Mission counterpart of {@link #findJobOrderSlice}.
   *
   * @param item the entry.
   * @param targetId the mission id.
   * @return the matching slice, or {@code null}.
   */
  private @Nullable InventoryMissionAllocation findMissionSlice(
      @NotNull InventoryItem item, UUID targetId) {
    return item.getMissionAllocations().stream()
        .filter(a -> targetId.equals(a.getMissionId()))
        .findFirst()
        .orElse(null);
  }

  /**
   * Records the audit event for an allocation add, change or remove (REQ-AUDIT-001) with PII-free
   * details only.
   *
   * @param type the allocation event type
   * @param item the entry the slice belongs to
   * @param field the dimension written
   * @param ref the target reference (order display id or mission name)
   * @param amount the slice amount, or {@code null} for a removal
   */
  private void recordAllocation(
      InventoryAuditEventType type,
      InventoryItem item,
      InventoryAllocationDimension field,
      @Nullable String ref,
      @Nullable Double amount) {
    AuditDetails details = AuditDetails.of("dim", field).with("ref", ref);
    if (amount != null) {
      details = details.with("qty", amount);
    }
    auditRecorder.record(
        type, item.getId(), InventoryAuditLabels.label(item), item.getUser().getId(), details);
  }

  /**
   * Rejects earmarking an entry to a job order that does not need its catalogue item: a game-item
   * row needs an ITEM order requesting the game item (REQ-INV-031), material stock an order that
   * requires the material (REQ-ORDERS-018). Must run inside a transaction.
   *
   * @param item the entry, with its material or game item set
   * @param jobOrderId the order the entry is being earmarked to
   * @throws NotFoundException when the order does not exist or lies outside the caller's scope
   * @throws BadRequestException when the order does not need the entry's catalogue item
   */
  private void assertRequiredByJobOrder(@NotNull InventoryItem item, UUID jobOrderId) {
    if (item.getGameItem() != null) {
      assertGameItemRequiredByJobOrder(item.getGameItem(), jobOrderId);
    } else {
      assertMaterialRequiredByJobOrder(Objects.requireNonNull(item.getMaterial()), jobOrderId);
    }
  }

  /**
   * Rejects linking an item to a job order that does not require its material, since such stock
   * would never appear in the order (REQ-ORDERS-018). Must run inside a transaction.
   *
   * @param material the inventory item's material
   * @param jobOrderId the order the item is being linked to
   * @throws NotFoundException when the order does not exist or lies outside the caller's scope
   * @throws BadRequestException when the order does not require the material
   */
  private void assertMaterialRequiredByJobOrder(Material material, UUID jobOrderId) {
    Set<UUID> required =
        Entities.require(
            Optional.ofNullable(jobOrders.requiredMaterialIds(jobOrderId)), "JobOrder not found");
    if (!required.contains(material.getId())) {
      throw new BadRequestException(
          "Material "
              + material.getId()
              + " is not required by job order "
              + jobOrderId
              + "; an inventory item can only be linked to an order that needs its material.");
    }
  }

  /**
   * Rejects linking a game-item row to a job order that does not request that game item; a MATERIAL
   * order never accepts item stock (REQ-INV-031). Must run inside a transaction.
   *
   * @param gameItem the inventory row's game item
   * @param jobOrderId the order the row is being linked to
   * @throws NotFoundException when the order does not exist or lies outside the caller's scope
   * @throws BadRequestException when the order does not request the game item
   */
  private void assertGameItemRequiredByJobOrder(GameItem gameItem, UUID jobOrderId) {
    Set<UUID> required =
        Entities.require(
            Optional.ofNullable(jobOrders.requiredGameItemIds(jobOrderId)), "JobOrder not found");
    if (!required.contains(gameItem.getId())) {
      throw new BadRequestException(
          "Game item "
              + gameItem.getId()
              + " is not requested by job order "
              + jobOrderId
              + "; an item stock row can only be linked to an ITEM order that requests its game"
              + " item.");
    }
  }

  /**
   * Rejects a mission allocation on a game-item row, which may be allocated only to ITEM job orders
   * (REQ-INV-031).
   *
   * @param item the entry being written
   * @throws BadRequestException when the entry is a game-item row
   */
  private void assertMissionDimensionAllowed(InventoryItem item) {
    if (item.getGameItem() != null) {
      throw new BadRequestException("Game-item stock cannot be assigned to a mission");
    }
  }

  /**
   * Rejects a fractional allocation amount on a whole-unit entry ({@code PIECE} material or
   * game-item row).
   *
   * @param wholeUnits whether the entry only allows whole units
   * @param itemRow whether the entry is a game-item row (affects the message only)
   * @param amount the allocation amount to check
   * @throws BadRequestException when {@code wholeUnits} and {@code amount} is not whole
   */
  private static void requireWholeUnits(boolean wholeUnits, boolean itemRow, double amount) {
    if (wholeUnits && amount % 1 != 0) {
      throw new BadRequestException(
          itemRow
              ? "Amount must be a whole number for item stock"
              : "Amount must be a whole number for PIECE materials");
    }
  }
}
