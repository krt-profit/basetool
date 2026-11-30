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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.InventoryAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SelectableMaterials;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryItemDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.MissionEarmark;
import de.greluc.krt.profit.basetool.backend.inventory.api.OrderLinkedStockWriteObserver;
import de.greluc.krt.profit.basetool.backend.inventory.api.OverAllocationException;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItemService;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderAccessPolicy;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderEarmarkTargets;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;

/**
 * Mockito unit tests for the per-allocation write methods of {@link InventoryItemService}
 * (REQ-INV-027): {@code addAllocation}, {@code changeAllocation} and {@code removeAllocation},
 * covering every guard, the owner-or-logistician gate, the optimistic-lock echo and the not-found
 * paths.
 */
@ExtendWith({
  MockitoExtension.class,
  de.greluc.krt.profit.basetool.backend.support.InventoryWritePlanExtension.class
})
class InventoryItemServiceAllocationTest {

  private static final UUID OWNER = UUID.randomUUID();

  @Mock private InventoryItemRepository inventoryItemRepository;
  @Mock private UserRepository userRepository;
  @Mock private MaterialRepository materialRepository;
  @Mock private LocationRepository locationRepository;
  @Mock private JobOrderRepository jobOrderRepository;
  @Mock private InventoryEarmarkLookup earmarkTargets;
  @Mock private InventoryItemMapper inventoryItemMapper;
  @Mock private JobOrderItemService jobOrderItemService;
  @Mock private JobOrderAccessPolicy jobOrderAccessPolicy;
  @Mock private AuditService auditService;
  @Mock private InventoryAggregationService inventoryAggregationService;
  @Mock private InventoryCheckoutService inventoryCheckoutService;

  private InventoryItemService service;

  /** Wires the job-order requirement lookup over the mocked order repository and item service. */
  @BeforeEach
  void wireJobOrders() {
    InventoryOrderWrites orderWrites =
        new InventoryOrderWrites(
            inventoryItemRepository, org.mockito.Mockito.mock(OrderLinkedStockWriteObserver.class));
    service =
        new InventoryItemService(
            orderWrites,
            inventoryItemRepository,
            userRepository,
            new SelectableMaterials(materialRepository),
            null,
            null,
            locationRepository,
            earmarkTargets,
            inventoryItemMapper,
            null,
            null,
            null,
            new JobOrderEarmarkTargets(
                jobOrderRepository, jobOrderItemService, jobOrderAccessPolicy),
            auditService,
            inventoryAggregationService,
            inventoryCheckoutService,
            null,
            new de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryProvisionRecorder(
                orderWrites));
    lenient().when(jobOrderAccessPolicy.canSeeJobOrder(any(JobOrder.class))).thenReturn(true);
  }

  private final UUID itemId = UUID.randomUUID();
  private final UUID materialId = UUID.randomUUID();

  private Material scuMaterial() {
    Material m = new Material();
    m.setId(materialId);
    m.setName("Aslarite");
    m.setQuantityType(QuantityType.SCU);
    return m;
  }

  private InventoryItem entry(double amount) {
    User user = new User();
    user.setId(OWNER);
    InventoryItem item = new InventoryItem();
    item.setId(itemId);
    item.setVersion(1L);
    item.setAmount(amount);
    item.setPersonal(false);
    item.setUser(user);
    item.setMaterial(scuMaterial());
    item.setJobOrderAllocations(new ArrayList<>());
    item.setMissionAllocations(new ArrayList<>());
    return item;
  }

  private JobOrder jobOrder(UUID id, int displayId) {
    JobOrder jo = new JobOrder();
    jo.setId(id);
    jo.setDisplayId(displayId);
    return jo;
  }

  private Mission mission(UUID id, String name) {
    Mission m = new Mission();
    m.setId(id);
    m.setName(name);
    return m;
  }

  private void addJobOrderSlice(InventoryItem item, JobOrder order, double amount) {
    InventoryJobOrderAllocation slice = new InventoryJobOrderAllocation();
    slice.setInventoryItem(item);
    slice.setJobOrderId(order.getId());
    slice.setAmount(amount);
    item.addJobOrderAllocation(slice);
  }

  private InventoryItemDto sentinelDto() {
    return new InventoryItemDto(
        itemId, null, null, null, null, 750, 10.0, false, false, List.of(), 0.0, List.of(), 0.0,
        null, null, 2L, null, null);
  }

  @Test
  void addAllocation_jobOrder_addsSliceAndAudits() {
    InventoryItem item = entry(10.0);
    UUID orderId = UUID.randomUUID();
    JobOrder order = jobOrder(orderId, 42);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(jobOrderItemService.requiredMaterialIds(order)).thenReturn(Set.of(materialId));
    when(inventoryItemRepository.saveAndFlush(item)).thenReturn(item);
    InventoryItemDto dtoOut = sentinelDto();
    when(inventoryItemMapper.toDto(item)).thenReturn(dtoOut);

    InventoryItemDto result =
        service.addAllocation(
            itemId,
            new InventoryAllocationWriteDto(
                InventoryAllocationDimension.JOB_ORDER, orderId, 4.0, 1L, null),
            OWNER,
            false);

    assertEquals(2L, result.version());
    assertEquals(1, item.getJobOrderAllocations().size());
    assertEquals(4.0, item.getJobOrderAllocations().get(0).getAmount(), 1e-9);
    assertEquals(order.getId(), item.getJobOrderAllocations().get(0).getJobOrderId());
    verify(auditService)
        .record(
            eq(InventoryAuditEventType.INVENTORY_ALLOCATION_ADDED),
            eq(itemId),
            any(),
            eq(item.getUser().getId()),
            any());
  }

  @Test
  void addAllocation_mission_addsSlice() {
    InventoryItem item = entry(10.0);
    UUID missionId = UUID.randomUUID();
    Mission m = mission(missionId, "Op Nightfall");
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(earmarkTargets.missionForAllocation(missionId))
        .thenReturn(new MissionEarmark(missionId, m.getName(), m.getPlannedStartTime()));
    when(inventoryItemRepository.saveAndFlush(item)).thenReturn(item);
    when(inventoryItemMapper.toDto(item)).thenReturn(sentinelDto());

    service.addAllocation(
        itemId,
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.MISSION, missionId, 6.0, 1L, null),
        OWNER,
        false);

    assertEquals(1, item.getMissionAllocations().size());
    assertEquals(6.0, item.getMissionAllocations().get(0).getAmount(), 1e-9);
  }

  @Test
  void addAllocation_overAllocating_throws422() {
    InventoryItem item = entry(10.0);
    UUID orderA = UUID.randomUUID();
    UUID orderB = UUID.randomUUID();
    addJobOrderSlice(item, jobOrder(orderA, 1), 8.0);
    JobOrder b = jobOrder(orderB, 2);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(jobOrderRepository.findById(orderB)).thenReturn(Optional.of(b));
    when(jobOrderItemService.requiredMaterialIds(b)).thenReturn(Set.of(materialId));

    assertThrows(
        OverAllocationException.class,
        () ->
            service.addAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, orderB, 5.0, 1L, null),
                OWNER,
                false));
    verify(inventoryItemRepository, never()).saveAndFlush(any());
  }

  @Test
  void addAllocation_fullyAllocating_isAllowed() {
    InventoryItem item = entry(10.0);
    UUID orderA = UUID.randomUUID();
    UUID orderB = UUID.randomUUID();
    addJobOrderSlice(item, jobOrder(orderA, 1), 6.0);
    JobOrder b = jobOrder(orderB, 2);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(jobOrderRepository.findById(orderB)).thenReturn(Optional.of(b));
    when(jobOrderItemService.requiredMaterialIds(b)).thenReturn(Set.of(materialId));
    when(inventoryItemRepository.saveAndFlush(item)).thenReturn(item);
    when(inventoryItemMapper.toDto(item)).thenReturn(sentinelDto());

    service.addAllocation(
        itemId,
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.JOB_ORDER, orderB, 4.0, 1L, null),
        OWNER,
        false);

    assertEquals(2, item.getJobOrderAllocations().size());
  }

  @Test
  void addAllocation_personalEntry_throwsBadRequest() {
    InventoryItem item = entry(10.0);
    item.setPersonal(true);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));

    assertThrows(
        BadRequestException.class,
        () ->
            service.addAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, UUID.randomUUID(), 4.0, 1L, null),
                OWNER,
                false));
    verify(inventoryItemRepository, never()).saveAndFlush(any());
  }

  @Test
  void addAllocation_materialNotRequiredByOrder_throwsBadRequest() {
    InventoryItem item = entry(10.0);
    UUID orderId = UUID.randomUUID();
    JobOrder order = jobOrder(orderId, 7);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(jobOrderItemService.requiredMaterialIds(order)).thenReturn(Set.of(UUID.randomUUID()));

    assertThrows(
        BadRequestException.class,
        () ->
            service.addAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, orderId, 4.0, 1L, null),
                OWNER,
                false));
  }

  @Test
  void addAllocation_duplicateTarget_throwsBadRequest() {
    InventoryItem item = entry(10.0);
    UUID orderId = UUID.randomUUID();
    JobOrder order = jobOrder(orderId, 9);
    addJobOrderSlice(item, order, 3.0);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(jobOrderItemService.requiredMaterialIds(order)).thenReturn(Set.of(materialId));

    BadRequestException ex =
        assertThrows(
            BadRequestException.class,
            () ->
                service.addAllocation(
                    itemId,
                    new InventoryAllocationWriteDto(
                        InventoryAllocationDimension.JOB_ORDER, orderId, 2.0, 1L, null),
                    OWNER,
                    false));

    assertEquals("error.inventory.allocation.duplicate.jobOrder", ex.getMessage());
  }

  @Test
  void addAllocation_duplicateMissionTarget_throwsBadRequestWithI18nKey() {
    InventoryItem item = entry(10.0);
    UUID missionId = UUID.randomUUID();
    Mission m = mission(missionId, "Op Nightfall");
    InventoryMissionAllocation slice = new InventoryMissionAllocation();
    slice.setInventoryItem(item);
    slice.setMissionId(m.getId());
    slice.setAmount(3.0);
    item.addMissionAllocation(slice);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(earmarkTargets.missionForAllocation(missionId))
        .thenReturn(new MissionEarmark(missionId, m.getName(), m.getPlannedStartTime()));

    BadRequestException ex =
        assertThrows(
            BadRequestException.class,
            () ->
                service.addAllocation(
                    itemId,
                    new InventoryAllocationWriteDto(
                        InventoryAllocationDimension.MISSION, missionId, 2.0, 1L, null),
                    OWNER,
                    false));

    assertEquals("error.inventory.allocation.duplicate.mission", ex.getMessage());
  }

  @Test
  void addAllocation_fractionalPieceAmount_throwsBadRequest() {
    InventoryItem item = entry(10.0);
    item.getMaterial().setQuantityType(QuantityType.PIECE);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));

    BadRequestException ex =
        assertThrows(
            BadRequestException.class,
            () ->
                service.addAllocation(
                    itemId,
                    new InventoryAllocationWriteDto(
                        InventoryAllocationDimension.JOB_ORDER, UUID.randomUUID(), 1.5, 1L, null),
                    OWNER,
                    false));
    assertEquals("A PIECE allocation amount must be a whole number", ex.getMessage());
  }

  /**
   * Builds a managed-like game-item stock row: game item set, material and quality {@code null},
   * non-personal, version 1.
   *
   * @param amount the row's amount.
   * @param gameItemId the stocked game item's id.
   * @return the assembled item row.
   */
  private InventoryItem itemEntry(double amount, UUID gameItemId) {
    InventoryItem item = entry(amount);
    item.setMaterial(null);
    item.setQuality(null);
    GameItem gameItem = new GameItem();
    gameItem.setId(gameItemId);
    gameItem.setName("Quantum Drive");
    item.setGameItem(gameItem);
    return item;
  }

  @Test
  void addAllocation_jobOrder_onItemRow_qualifyingItemOrder_addsSlice() {
    UUID gameItemId = UUID.randomUUID();
    InventoryItem item = itemEntry(10.0, gameItemId);
    UUID orderId = UUID.randomUUID();
    JobOrder order = jobOrder(orderId, 42);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(jobOrderItemService.requiredGameItemIds(order)).thenReturn(Set.of(gameItemId));
    when(inventoryItemRepository.saveAndFlush(item)).thenReturn(item);
    when(inventoryItemMapper.toDto(item)).thenReturn(sentinelDto());

    service.addAllocation(
        itemId,
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.JOB_ORDER, orderId, 4.0, 1L, null),
        OWNER,
        false);

    assertEquals(1, item.getJobOrderAllocations().size());
    assertEquals(order.getId(), item.getJobOrderAllocations().get(0).getJobOrderId());
    verify(jobOrderItemService, never()).requiredMaterialIds(any(JobOrder.class));
  }

  @Test
  void addAllocation_jobOrder_onItemRow_orderNotRequestingItem_throwsBadRequest() {
    InventoryItem item = itemEntry(10.0, UUID.randomUUID());
    UUID orderId = UUID.randomUUID();
    JobOrder order = jobOrder(orderId, 7);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(jobOrderItemService.requiredGameItemIds(order)).thenReturn(Set.of(UUID.randomUUID()));

    assertThrows(
        BadRequestException.class,
        () ->
            service.addAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, orderId, 4.0, 1L, null),
                OWNER,
                false));
    verify(inventoryItemRepository, never()).saveAndFlush(any());
  }

  @Test
  void addAllocation_mission_onItemRow_throwsBadRequest() {
    InventoryItem item = itemEntry(10.0, UUID.randomUUID());
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));

    assertThrows(
        BadRequestException.class,
        () ->
            service.addAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.MISSION, UUID.randomUUID(), 2.0, 1L, null),
                OWNER,
                false));
    verify(inventoryItemRepository, never()).saveAndFlush(any());
    verifyNoMissionLookups();
  }

  @Test
  void changeAllocation_mission_onItemRow_throwsBadRequest() {
    InventoryItem item = itemEntry(10.0, UUID.randomUUID());
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));

    assertThrows(
        BadRequestException.class,
        () ->
            service.changeAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.MISSION, UUID.randomUUID(), 3.0, 1L, null),
                OWNER,
                false));
    verify(inventoryItemRepository, never()).saveAndFlush(any());
    verifyNoMissionLookups();
  }

  @Test
  void addAllocation_fractionalAmount_onItemRow_throwsBadRequest() {
    InventoryItem item = itemEntry(10.0, UUID.randomUUID());
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));

    BadRequestException ex =
        assertThrows(
            BadRequestException.class,
            () ->
                service.addAllocation(
                    itemId,
                    new InventoryAllocationWriteDto(
                        InventoryAllocationDimension.JOB_ORDER, UUID.randomUUID(), 1.5, 1L, null),
                    OWNER,
                    false));
    assertEquals("An item allocation amount must be a whole number", ex.getMessage());
    verify(inventoryItemRepository, never()).saveAndFlush(any());
  }

  /** Asserts the mission repository was never consulted (the item-row guard fires first). */
  private void verifyNoMissionLookups() {
    verify(earmarkTargets, never()).mission(any());
  }

  @Test
  void addAllocation_missingAmount_throwsBadRequest() {
    InventoryItem item = entry(10.0);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));

    assertThrows(
        BadRequestException.class,
        () ->
            service.addAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, UUID.randomUUID(), null, 1L, null),
                OWNER,
                false));
  }

  @Test
  void addAllocation_staleVersion_throws409() {
    InventoryItem item = entry(10.0);
    item.setVersion(5L);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));

    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () ->
            service.addAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, UUID.randomUUID(), 4.0, 1L, null),
                OWNER,
                false));
  }

  @Test
  void addAllocation_unknownEntry_throws404() {
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.empty());

    assertThrows(
        NotFoundException.class,
        () ->
            service.addAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, UUID.randomUUID(), 4.0, 1L, null),
                OWNER,
                false));
  }

  @Test
  void changeAllocation_updatesAmount() {
    InventoryItem item = entry(10.0);
    UUID orderId = UUID.randomUUID();
    addJobOrderSlice(item, jobOrder(orderId, 3), 3.0);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(inventoryItemRepository.saveAndFlush(item)).thenReturn(item);
    when(inventoryItemMapper.toDto(item)).thenReturn(sentinelDto());

    service.changeAllocation(
        itemId,
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.JOB_ORDER, orderId, 7.0, 1L, null),
        OWNER,
        false);

    assertEquals(7.0, item.getJobOrderAllocations().get(0).getAmount(), 1e-9);
    verify(auditService)
        .record(
            eq(InventoryAuditEventType.INVENTORY_ALLOCATION_CHANGED),
            eq(itemId),
            any(),
            any(),
            any());
  }

  @Test
  void changeAllocation_overAllocating_throws422() {
    InventoryItem item = entry(10.0);
    UUID orderA = UUID.randomUUID();
    UUID orderB = UUID.randomUUID();
    addJobOrderSlice(item, jobOrder(orderA, 1), 6.0);
    addJobOrderSlice(item, jobOrder(orderB, 2), 3.0);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));

    assertThrows(
        OverAllocationException.class,
        () ->
            service.changeAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, orderA, 8.0, 1L, null),
                OWNER,
                false));
  }

  @Test
  void changeAllocation_unknownSlice_throws404() {
    InventoryItem item = entry(10.0);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));

    assertThrows(
        NotFoundException.class,
        () ->
            service.changeAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, UUID.randomUUID(), 2.0, 1L, null),
                OWNER,
                false));
  }

  @Test
  void removeAllocation_removesSlice() {
    InventoryItem item = entry(10.0);
    UUID missionId = UUID.randomUUID();
    InventoryMissionAllocation slice = new InventoryMissionAllocation();
    slice.setInventoryItem(item);
    slice.setMissionId(missionId);
    when(earmarkTargets.mission(missionId))
        .thenReturn(new MissionEarmark(missionId, "Op Dawn", null));
    slice.setAmount(5.0);
    item.addMissionAllocation(slice);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(inventoryItemRepository.saveAndFlush(item)).thenReturn(item);
    when(inventoryItemMapper.toDto(item)).thenReturn(sentinelDto());

    service.removeAllocation(
        itemId,
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.MISSION, missionId, null, 1L, null),
        OWNER,
        false);

    assertTrue(item.getMissionAllocations().isEmpty());
    verify(auditService)
        .record(
            eq(InventoryAuditEventType.INVENTORY_ALLOCATION_REMOVED),
            eq(itemId),
            any(),
            any(),
            any());
  }

  @Test
  void allocationWrites_byAMemberOnAnotherMembersEntry_areRefusedBeforeAnyWrite() {
    InventoryItem item = entry(10.0);
    UUID orderId = UUID.randomUUID();
    addJobOrderSlice(item, jobOrder(orderId, 7), 2.0);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    UUID otherMember = UUID.randomUUID();

    assertThrows(
        AccessDeniedException.class,
        () ->
            service.addAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, UUID.randomUUID(), 1.0, 1L, null),
                otherMember,
                false));
    assertThrows(
        AccessDeniedException.class,
        () ->
            service.changeAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, orderId, 3.0, 1L, null),
                otherMember,
                false));
    assertThrows(
        AccessDeniedException.class,
        () ->
            service.removeAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.JOB_ORDER, orderId, null, 1L, null),
                otherMember,
                false));

    assertEquals(1, item.getJobOrderAllocations().size());
    assertEquals(2.0, item.getJobOrderAllocations().get(0).getAmount(), 1e-9);
    verify(inventoryItemRepository, never()).saveAndFlush(any());
    verify(auditService, never()).record(any(), any(), any(), any(), any());
  }

  @Test
  void changeAllocation_byALogisticianOnAnotherMembersEntry_changesTheSlice() {
    InventoryItem item = entry(10.0);
    UUID orderId = UUID.randomUUID();
    addJobOrderSlice(item, jobOrder(orderId, 7), 2.0);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));
    when(inventoryItemRepository.saveAndFlush(item)).thenReturn(item);
    when(inventoryItemMapper.toDto(item)).thenReturn(sentinelDto());

    service.changeAllocation(
        itemId,
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.JOB_ORDER, orderId, 3.0, 1L, null),
        UUID.randomUUID(),
        true);

    assertEquals(3.0, item.getJobOrderAllocations().get(0).getAmount(), 1e-9);
    verify(auditService)
        .record(
            eq(InventoryAuditEventType.INVENTORY_ALLOCATION_CHANGED),
            eq(itemId),
            any(),
            any(),
            any());
  }

  @Test
  void removeAllocation_unknownSlice_throws404() {
    InventoryItem item = entry(10.0);
    when(inventoryItemRepository.findByIdForAllocationWrite(itemId)).thenReturn(Optional.of(item));

    assertThrows(
        NotFoundException.class,
        () ->
            service.removeAllocation(
                itemId,
                new InventoryAllocationWriteDto(
                    InventoryAllocationDimension.MISSION, UUID.randomUUID(), null, 1L, null),
                OWNER,
                false));
  }
}
