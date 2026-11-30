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

package de.greluc.krt.profit.basetool.backend;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.InventoryAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.inventory.api.OverAllocationException;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockChangeObserver;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockChangeReason;
import de.greluc.krt.profit.basetool.backend.inventory.internal.BulkCheckoutRequest;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryAllocations;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryCheckoutService;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItem;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemMapper;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceEntryRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.support.InventoryCheckoutFixtures;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;

/** Unit tests for the bulk checkout functionality in {@link InventoryCheckoutService}. */
@ExtendWith({
  MockitoExtension.class,
  de.greluc.krt.profit.basetool.backend.support.InventoryWritePlanExtension.class
})
class InventoryItemServiceBulkCheckoutTest {

  @BeforeEach
  void wireCheckoutGraph() {
    inventoryItemService =
        InventoryCheckoutFixtures.create(
            inventoryItemRepository,
            userRepository,
            locationRepository,
            null,
            null,
            null,
            offerRatchet,
            inventoryItemMapper,
            null,
            null,
            auditService,
            eventPublisher);
  }

  @Mock private InventoryItemRepository inventoryItemRepository;
  @Mock private UserRepository userRepository;
  @Mock private MaterialRepository materialRepository;
  @Mock private LocationRepository locationRepository;
  @Mock private JobOrderRepository jobOrderRepository;
  @Mock private MissionRepository missionRepository;
  @Mock private MissionFinanceEntryRepository missionFinanceEntryRepository;
  @Mock private MissionParticipantRepository missionParticipantRepository;
  @Mock private InventoryItemMapper inventoryItemMapper;
  @Mock private MaterialMapper materialMapper;

  @Mock private StockChangeObserver offerRatchet;
  @Mock private AuditService auditService;
  @Mock private ApplicationEventPublisher eventPublisher;
  private InventoryCheckoutService inventoryItemService;

  private User userWithId(UUID id) {
    User u = new User();
    u.setId(id);
    return u;
  }

  private InventoryItem itemOwnedBy(UUID itemId, UUID ownerId) {
    InventoryItem item = new InventoryItem();
    item.setId(itemId);
    item.setUser(userWithId(ownerId));
    return item;
  }

  @Test
  void bulkCheckout_successfullyRemovesMultipleItems() {
    UUID userId = UUID.randomUUID();
    UUID itemId1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID itemId2 = UUID.fromString("00000000-0000-0000-0000-000000000002");

    InventoryItem item1 = itemOwnedBy(itemId1, userId);
    InventoryItem item2 = itemOwnedBy(itemId2, userId);

    when(inventoryItemRepository.lockById(itemId1)).thenReturn(Optional.of(item1));
    when(inventoryItemRepository.lockById(itemId2)).thenReturn(Optional.of(item2));

    BulkCheckoutRequest request = new BulkCheckoutRequest(List.of(itemId1, itemId2));

    inventoryItemService.bulkCheckout(request, userId);

    InOrder order = inOrder(offerRatchet, inventoryItemRepository);
    order
        .verify(offerRatchet)
        .beforeDelete(List.of(itemId1, itemId2), StockChangeReason.BULK_CHECKOUT);
    order.verify(inventoryItemRepository).deleteAllById(List.of(itemId1, itemId2));
  }

  @Test
  void bulkCheckout_recordsBulkCheckedOutAuditEventWithCount() {
    UUID userId = UUID.randomUUID();
    UUID itemId1 = UUID.randomUUID();
    UUID itemId2 = UUID.randomUUID();

    when(inventoryItemRepository.lockById(itemId1))
        .thenReturn(Optional.of(itemOwnedBy(itemId1, userId)));
    when(inventoryItemRepository.lockById(itemId2))
        .thenReturn(Optional.of(itemOwnedBy(itemId2, userId)));

    BulkCheckoutRequest request = new BulkCheckoutRequest(List.of(itemId1, itemId2));

    inventoryItemService.bulkCheckout(request, userId);

    ArgumentCaptor<CharSequence> details = ArgumentCaptor.forClass(CharSequence.class);
    verify(auditService)
        .record(
            eq(InventoryAuditEventType.INVENTORY_BULK_CHECKED_OUT),
            isNull(),
            isNull(),
            eq(userId),
            details.capture());
    assertTrue(
        details.getValue().toString().contains("count=2"),
        "the audit details must carry the removed item count");
  }

  @Test
  void bulkCheckout_deletesEarmarkedItem_allocationsCascadeAway() {
    UUID userId = UUID.randomUUID();
    UUID itemId = UUID.randomUUID();

    InventoryItem item = itemOwnedBy(itemId, userId);
    item.setAmount(10.0);
    JobOrder jobOrder = new JobOrder();
    jobOrder.setId(UUID.randomUUID());
    Mission mission = new Mission();
    mission.setId(UUID.randomUUID());
    InventoryAllocations.addJobOrder(item, jobOrder.getId(), item.getAmount(), false);
    InventoryAllocations.addMission(item, mission.getId(), item.getAmount());

    when(inventoryItemRepository.lockById(itemId)).thenReturn(Optional.of(item));

    BulkCheckoutRequest request = new BulkCheckoutRequest(List.of(itemId));

    inventoryItemService.bulkCheckout(request, userId);

    verify(inventoryItemRepository).deleteAllById(List.of(itemId));
  }

  @Test
  void bulkCheckout_refusesARowWithAPledgedDonation_andRemovesNothing() {
    UUID userId = UUID.randomUUID();
    UUID freeItemId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID pledgedItemId = UUID.fromString("00000000-0000-0000-0000-000000000002");

    InventoryItem freeItem = itemOwnedBy(freeItemId, userId);
    InventoryItem pledgedItem = itemOwnedBy(pledgedItemId, userId);
    pledgedItem.setAmount(10.0);
    InventoryAllocations.addDonation(pledgedItem, UUID.randomUUID(), 2.0);

    when(inventoryItemRepository.lockById(freeItemId)).thenReturn(Optional.of(freeItem));
    when(inventoryItemRepository.lockById(pledgedItemId)).thenReturn(Optional.of(pledgedItem));

    BulkCheckoutRequest request = new BulkCheckoutRequest(List.of(freeItemId, pledgedItemId));

    assertThrows(
        OverAllocationException.class, () -> inventoryItemService.bulkCheckout(request, userId));

    verify(offerRatchet, never()).beforeDelete(any(), any());
    verify(inventoryItemRepository, never()).deleteAllById(any());
    verifyNoInteractions(auditService);
  }

  @Test
  void bulkCheckout_throwsAccessDenied_whenItemBelongsToAnotherUser() {
    UUID currentUserId = UUID.randomUUID();
    UUID otherUserId = UUID.randomUUID();
    UUID itemId = UUID.randomUUID();

    InventoryItem item = itemOwnedBy(itemId, otherUserId);
    when(inventoryItemRepository.lockById(itemId)).thenReturn(Optional.of(item));

    BulkCheckoutRequest request = new BulkCheckoutRequest(List.of(itemId));

    assertThrows(
        AccessDeniedException.class,
        () -> inventoryItemService.bulkCheckout(request, currentUserId));

    verify(inventoryItemRepository, never()).deleteAllById(any());
  }

  @Test
  void bulkCheckout_throwsNotFound_whenItemDoesNotExist() {
    UUID userId = UUID.randomUUID();
    UUID missingItemId = UUID.randomUUID();

    when(inventoryItemRepository.lockById(missingItemId)).thenReturn(Optional.empty());

    BulkCheckoutRequest request = new BulkCheckoutRequest(List.of(missingItemId));

    assertThrows(NotFoundException.class, () -> inventoryItemService.bulkCheckout(request, userId));

    verify(inventoryItemRepository, never()).deleteAllById(any());
  }

  @Test
  void bulkCheckoutRequest_failsValidation_whenItemIdsIsEmpty() {
    Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    BulkCheckoutRequest request = new BulkCheckoutRequest(List.of());

    Set<ConstraintViolation<BulkCheckoutRequest>> violations = validator.validate(request);

    assertFalse(violations.isEmpty(), "Validation should fail for empty itemIds list");
  }

  @Test
  void bulkCheckoutRequest_failsValidation_whenItemIdsIsNull() {
    Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    BulkCheckoutRequest request = new BulkCheckoutRequest(null);

    Set<ConstraintViolation<BulkCheckoutRequest>> violations = validator.validate(request);

    assertFalse(violations.isEmpty(), "Validation should fail for null itemIds");
  }

  @Test
  void bulkCheckout_stopsImmediately_whenFirstItemBelongsToOtherUser() {
    UUID currentUserId = UUID.randomUUID();
    UUID otherUserId = UUID.randomUUID();
    UUID itemId1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID itemId2 = UUID.fromString("00000000-0000-0000-0000-000000000002");

    InventoryItem foreignItem = itemOwnedBy(itemId1, otherUserId);
    when(inventoryItemRepository.lockById(itemId1)).thenReturn(Optional.of(foreignItem));

    BulkCheckoutRequest request = new BulkCheckoutRequest(List.of(itemId1, itemId2));

    assertThrows(
        AccessDeniedException.class,
        () -> inventoryItemService.bulkCheckout(request, currentUserId));

    verify(inventoryItemRepository, never()).lockById(itemId2);
    verify(inventoryItemRepository, never()).deleteAllById(any());
  }
}
