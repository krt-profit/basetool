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

package de.greluc.krt.profit.basetool.backend.joborder.internal;

import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.squadron;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.InventoryAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.JobOrderAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.inventory.api.AllocationReductionDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.OrderLinkedStockWriteObserver;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockChangeObserver;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockChangeReason;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryAllocations;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItem;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemRepository;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryOrderWrites;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryStockCommands;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderHandover;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderHandoverDto;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderHandoverMapper;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.OrgUnitKind;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipQueryService;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith({
  MockitoExtension.class,
  de.greluc.krt.profit.basetool.backend.support.InventoryWritePlanExtension.class
})
class JobOrderHandoverServiceTest {

  private static final UUID GIVER_ID = UUID.randomUUID();
  private static final String GIVER_HANDLE = "Chewie";

  @Mock private JobOrderResponsibilityGuard responsibilityGuard;

  @Mock private JobOrderRepository jobOrderRepository;
  @Mock private JobOrderHandoverRepository jobOrderHandoverRepository;
  @Mock private InventoryItemRepository inventoryItemRepository;
  @Mock private StockChangeObserver offerRatchet;
  @Mock private JobOrderHandoverMapper jobOrderHandoverMapper;
  @Mock private JobOrderService jobOrderService;
  @Mock private UserService userService;
  @Mock private OrgUnitMembershipQueryService orgUnitMembershipQueryService;

  @Mock
  private de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository orgUnitRepository;

  @Mock private AuditService auditService;
  @Mock private JobOrderHandoverGivers givers;
  private JobOrderHandoverService service;

  private User giver;
  private UUID orderId;
  private UUID inventoryId;
  private UUID materialId;
  private JobOrder order;
  private InventoryItem inventoryItem;
  private de.greluc.krt.profit.basetool.backend.catalogue.api.Material material;
  private de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial jobOrderMaterial;

  @BeforeEach
  void setUp() {
    var promises = org.mockito.Mockito.mock(MaterialPromiseCoordinator.class);
    var stockCommands =
        new InventoryStockCommands(
            new InventoryOrderWrites(
                inventoryItemRepository,
                org.mockito.Mockito.mock(OrderLinkedStockWriteObserver.class)),
            inventoryItemRepository,
            null,
            null,
            null,
            auditService,
            null,
            offerRatchet,
            null);
    service =
        new JobOrderHandoverService(
            jobOrderRepository,
            promises,
            org.mockito.Mockito.mock(JobOrderAccessPolicy.class),
            MaterialHandoverPlannerFixtures.planner(
                () -> order,
                inventoryItemRepository,
                stockCommands,
                jobOrderRepository,
                responsibilityGuard,
                promises),
            jobOrderHandoverRepository,
            stockCommands,
            jobOrderHandoverMapper,
            jobOrderService,
            userService,
            orgUnitMembershipQueryService,
            orgUnitRepository,
            auditService,
            givers);
    orderId = UUID.randomUUID();
    inventoryId = UUID.randomUUID();
    materialId = UUID.randomUUID();
    order = new JobOrder();
    order.setId(orderId);

    material = new de.greluc.krt.profit.basetool.backend.catalogue.api.Material();
    material.setId(materialId);

    jobOrderMaterial = new de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial();
    jobOrderMaterial.setId(UUID.randomUUID());
    jobOrderMaterial.setMaterial(material);
    jobOrderMaterial.setAmount(10.0);
    jobOrderMaterial.setQualityTier(
        de.greluc.krt.profit.basetool.backend.support.QualityTierFixtures.none());
    order.addMaterial(jobOrderMaterial);

    inventoryItem = new InventoryItem();
    inventoryItem.setId(inventoryId);
    inventoryItem.setMaterial(material);
    inventoryItem.setAmount(10.0);
    InventoryAllocations.addJobOrder(
        inventoryItem, order.getId(), inventoryItem.getAmount(), false);

    giver = new User();
    giver.setId(GIVER_ID);
    giver.setUsername("chewie");
    giver.setDisplayName(GIVER_HANDLE);
    lenient()
        .when(givers.require(order, GIVER_ID))
        .thenReturn(new JobOrderHandoverGivers.Giver(giver, GIVER_HANDLE));
  }

  /**
   * The handover names the member who handed it over with their handle snapshot, and the audit
   * event targets that member (REQ-ORDERS-079).
   */
  @Test
  void createHandover_stampsTheHandingOverMember_andAuditsThemAsTarget() {
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(),
            GIVER_ID,
            "HanSolo",
            null,
            List.of(new JobOrderHandoverItemCreateDto(inventoryId, 4.0, null, null)));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    ArgumentCaptor<JobOrderHandover> saved = ArgumentCaptor.forClass(JobOrderHandover.class);
    verify(jobOrderHandoverRepository).save(saved.capture());
    assertSame(giver, saved.getValue().getHandingOverUser());
    assertEquals(GIVER_HANDLE, saved.getValue().getHandingOverHandle());
    assertEquals("HanSolo", saved.getValue().getRecipientHandle());
    verify(auditService)
        .record(
            eq(JobOrderAuditEventType.JOB_ORDER_HANDOVER_CREATED),
            eq(orderId),
            any(),
            eq(GIVER_ID),
            any());
  }

  /**
   * The executing-unit snapshot records the unit the executor's Staffel lookup resolves only when
   * it is a Staffel (REQ-DATA-013).
   *
   * @param kind the kind of the resolved unit
   */
  @ParameterizedTest
  @EnumSource(OrgUnitKind.class)
  void createHandover_recordsOnlyAStaffelAsTheExecutingUnit(OrgUnitKind kind) {
    OrgUnit unit = OrgUnitFixtures.unit(kind, UUID.randomUUID());
    User executor = new User();
    executor.setId(UUID.randomUUID());
    when(userService.getCurrentUser()).thenReturn(Optional.of(executor));
    when(orgUnitMembershipQueryService.findExecutingStaffelForOrder(eq(executor.getId()), any()))
        .thenReturn(Optional.of(unit.getId()));
    when(orgUnitRepository.findById(unit.getId())).thenReturn(Optional.of(unit));
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(),
            GIVER_ID,
            "HanSolo",
            null,
            List.of(new JobOrderHandoverItemCreateDto(inventoryId, 4.0, null, null)));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    ArgumentCaptor<JobOrderHandover> saved = ArgumentCaptor.forClass(JobOrderHandover.class);
    verify(jobOrderHandoverRepository).save(saved.capture());
    assertSame(executor, saved.getValue().getExecutingUser());
    assertSame(kind == OrgUnitKind.SQUADRON ? unit : null, saved.getValue().getExecutingSquadron());
  }

  /**
   * A handing-over member outside the processing unit fails the handover before any stock row, line
   * credit or record is touched (REQ-ORDERS-079).
   */
  @Test
  void createHandover_rejectsAGiverOutsideTheProcessingUnit_beforeAnyStockOrBookingChange() {
    UUID outsider = UUID.randomUUID();
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(),
            outsider,
            "HanSolo",
            null,
            List.of(new JobOrderHandoverItemCreateDto(inventoryId, 4.0, null, null)));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(givers.require(order, outsider))
        .thenThrow(new BadRequestException(JobOrderStockErrors.HANDING_OVER_NOT_MEMBER));

    BadRequestException ex =
        assertThrows(BadRequestException.class, () -> service.createHandover(orderId, createDto));

    assertEquals(JobOrderStockErrors.HANDING_OVER_NOT_MEMBER, ex.getMessage());
    assertEquals(10.0, inventoryItem.getAmount());
    assertEquals(0.0, jobOrderMaterial.getCreditedAmount(), 1e-9);
    verifyNoInteractions(
        inventoryItemRepository,
        offerRatchet,
        responsibilityGuard,
        jobOrderHandoverRepository,
        jobOrderService,
        auditService);
  }

  @Test
  void createHandover_shouldRejectItemOrder_soProductionRemainsTheSoleMaterialConsumer() {
    order.setType(de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderType.ITEM);
    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 4.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(), GIVER_ID, "HanSolo", "Rogue", List.of(itemDto));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));

    assertThrows(BadRequestException.class, () -> service.createHandover(orderId, createDto));
    assertEquals(10.0, inventoryItem.getAmount());
    verify(inventoryItemRepository, never()).save(any());
    verify(inventoryItemRepository, never()).delete(any());
  }

  /**
   * An over-delivery keeps the requested amount, credits the line up to its need and records the
   * rest as the item's surplus (REQ-ORDERS-077).
   */
  @Test
  void createHandover_creditsTheLineAndRecordsTheSurplus_whenMoreIsHandedOverThanRequested() {
    inventoryItem.setAmount(12.0);
    inventoryItem.getJobOrderAllocations().iterator().next().setAmount(12.0);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(),
            GIVER_ID,
            "HanSolo",
            "Rogue",
            List.of(new JobOrderHandoverItemCreateDto(inventoryId, 12.0, null, null)));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    org.mockito.ArgumentCaptor<JobOrderHandover> saved =
        org.mockito.ArgumentCaptor.forClass(JobOrderHandover.class);
    verify(jobOrderHandoverRepository).save(saved.capture());
    var item = saved.getValue().getItems().iterator().next();
    assertEquals(
        List.of(
            new de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderHandoverCredit(
                jobOrderMaterial.getId(), 10.0)),
        item.getCredits());
    assertEquals(2.0, item.getSurplusAmount(), 1e-9);
    assertEquals(10.0, jobOrderMaterial.getAmount());
    assertEquals(10.0, jobOrderMaterial.getCreditedAmount(), 1e-9);
    assertEquals(0.0, jobOrderMaterial.remainingAmount());
  }

  @Test
  void createHandover_shouldReduceInventoryAmount_whenAmountIsSmallerThanStock() {
    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 4.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(), GIVER_ID, "HanSolo", "Rogue", List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    assertEquals(6.0, inventoryItem.getAmount());
    assertEquals(10.0, jobOrderMaterial.getAmount(), "the requested amount is kept");
    assertEquals(6.0, jobOrderMaterial.remainingAmount());
    verify(inventoryItemRepository).save(inventoryItem);
    verify(inventoryItemRepository, never()).delete(any());
    verify(inventoryItemRepository, never())
        .findAllForJobOrderAllocationRelease(org.mockito.ArgumentMatchers.anyCollection());
    verify(jobOrderService, never()).completeJobOrderWithinTransaction(any());
    verify(jobOrderHandoverRepository).save(any(JobOrderHandover.class));
    verify(jobOrderRepository, times(2)).findById(orderId);
    verify(offerRatchet).lower(inventoryId, 6.0, StockChangeReason.HANDOVER);
  }

  @Test
  void createHandover_shouldAutoClampMissionEarmark_whenDualTaggedPartialHandover() {
    de.greluc.krt.profit.basetool.backend.mission.api.Mission mission =
        new de.greluc.krt.profit.basetool.backend.mission.api.Mission();
    mission.setId(UUID.randomUUID());
    InventoryAllocations.addMission(inventoryItem, mission.getId(), 10.0);

    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 4.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(), GIVER_ID, "HanSolo", "Rogue", List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    assertEquals(6.0, inventoryItem.getAmount());
    assertEquals(6.0, inventoryItem.getJobOrderAllocations().iterator().next().getAmount());
    assertEquals(6.0, inventoryItem.getMissionAllocations().iterator().next().getAmount());
    verify(inventoryItemRepository).save(inventoryItem);
  }

  @Test
  void createHandover_shouldApplyExplicitMissionPlan_whenAmbiguousMultiMission() {
    de.greluc.krt.profit.basetool.backend.mission.api.Mission missionA =
        new de.greluc.krt.profit.basetool.backend.mission.api.Mission();
    missionA.setId(UUID.randomUUID());
    de.greluc.krt.profit.basetool.backend.mission.api.Mission missionB =
        new de.greluc.krt.profit.basetool.backend.mission.api.Mission();
    missionB.setId(UUID.randomUUID());
    InventoryAllocations.addMission(inventoryItem, missionA.getId(), 6.0);
    InventoryAllocations.addMission(inventoryItem, missionB.getId(), 4.0);

    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(
            inventoryId, 4.0, List.of(new AllocationReductionDto(missionA.getId(), 4.0)), null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(), GIVER_ID, "HanSolo", "Rogue", List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    assertEquals(6.0, inventoryItem.getAmount());
    double missionAAmount =
        inventoryItem.getMissionAllocations().stream()
            .filter(a -> a.getMissionId().equals(missionA.getId()))
            .findFirst()
            .orElseThrow()
            .getAmount();
    double missionBAmount =
        inventoryItem.getMissionAllocations().stream()
            .filter(a -> a.getMissionId().equals(missionB.getId()))
            .findFirst()
            .orElseThrow()
            .getAmount();
    assertEquals(2.0, missionAAmount);
    assertEquals(4.0, missionBAmount);
  }

  @Test
  void createHandover_shouldReject_whenAmountExceedsOwnOrderSlice_withSiblingOrder() {
    JobOrder siblingOrder = new JobOrder();
    siblingOrder.setId(UUID.randomUUID());
    inventoryItem.removeJobOrderAllocationsIf(_ -> true);
    inventoryItem.setAmount(100.0);
    InventoryAllocations.addJobOrder(inventoryItem, order.getId(), 20.0, false);
    InventoryAllocations.addJobOrder(inventoryItem, siblingOrder.getId(), 70.0, false);

    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 50.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(), GIVER_ID, "HanSolo", "Rogue", List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));

    BadRequestException ex =
        assertThrows(BadRequestException.class, () -> service.createHandover(orderId, createDto));
    assertTrue(ex.getMessage().equals(JobOrderStockErrors.INSUFFICIENT_ALLOCATION));
    assertEquals(100.0, inventoryItem.getAmount());
    assertEquals(2, inventoryItem.getJobOrderAllocations().size());
    verify(inventoryItemRepository, never()).save(any());
    verify(inventoryItemRepository, never()).delete(any());
  }

  @Test
  void createHandover_shouldDeleteInventoryItem_whenAmountIsFullyHandedOver() {
    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 10.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "HanSolo", null, List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));

    de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderHandover[] persistedHandover =
        new de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderHandover[1];
    when(jobOrderHandoverRepository.save(any()))
        .thenAnswer(i -> {
          persistedHandover[0] = i.getArgument(0);
          return persistedHandover[0];
        });
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    assertEquals(0.0, jobOrderMaterial.remainingAmount());
    verify(inventoryItemRepository).delete(inventoryItem);
    verify(inventoryItemRepository, never()).save(any());
    verify(offerRatchet).beforeDelete(List.of(inventoryItem.getId()), StockChangeReason.HANDOVER);
    verify(offerRatchet, never()).lower(any(), anyDouble(), any());

    verify(jobOrderService).completeJobOrderWithinTransaction(order);
    verify(jobOrderRepository, times(2)).findById(orderId);
    verify(jobOrderHandoverRepository).save(any(JobOrderHandover.class));
    assertNotNull(persistedHandover[0]);
    assertEquals(1, persistedHandover[0].getItems().size());
    var snapshot = persistedHandover[0].getItems().iterator().next();
    assertEquals(material, snapshot.getMaterial());
    assertEquals(10.0, snapshot.getAmount());
  }

  @Test
  void createHandover_shouldThrowException_whenAmountExceedsStock() {
    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 11.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "HanSolo", null, List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));

    BadRequestException ex =
        assertThrows(BadRequestException.class, () -> service.createHandover(orderId, createDto));
    assertTrue(ex.getMessage().equals(JobOrderStockErrors.INSUFFICIENT_STOCK));
  }

  @Test
  void createHandover_shouldThrowException_whenJobOrderIsNullOnInventoryItem() {
    inventoryItem.removeJobOrderAllocationsIf(_ -> true);

    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 5.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "swing-by", null, List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));

    BadRequestException ex =
        assertThrows(BadRequestException.class, () -> service.createHandover(orderId, createDto));
    assertEquals(JobOrderStockErrors.ITEM_NOT_LINKED_TO_ORDER, ex.getMessage());
  }

  @Test
  void createHandover_shouldReduceBothJobOrderMaterialAmounts_whenTwoItemsHandedOver() {
    UUID inventoryId2 = UUID.randomUUID();
    UUID materialId2 = UUID.randomUUID();

    de.greluc.krt.profit.basetool.backend.catalogue.api.Material material2 =
        new de.greluc.krt.profit.basetool.backend.catalogue.api.Material();
    material2.setId(materialId2);

    de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial jobOrderMaterial2 =
        new de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial();
    jobOrderMaterial2.setQualityTier(
        de.greluc.krt.profit.basetool.backend.support.QualityTierFixtures.none());
    jobOrderMaterial2.setId(UUID.randomUUID());
    jobOrderMaterial2.setMaterial(material2);
    jobOrderMaterial2.setAmount(8.0);
    order.addMaterial(jobOrderMaterial2);

    InventoryItem inventoryItem2 = new InventoryItem();
    inventoryItem2.setId(inventoryId2);
    inventoryItem2.setMaterial(material2);
    inventoryItem2.setAmount(8.0);
    InventoryAllocations.addJobOrder(
        inventoryItem2, order.getId(), inventoryItem2.getAmount(), false);

    JobOrderHandoverItemCreateDto itemDto1 =
        new JobOrderHandoverItemCreateDto(inventoryId, 5.0, null, null);
    JobOrderHandoverItemCreateDto itemDto2 =
        new JobOrderHandoverItemCreateDto(inventoryId2, 8.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(), GIVER_ID, "swing-by", null, List.of(itemDto1, itemDto2));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(inventoryItemRepository.lockById(inventoryId2)).thenReturn(Optional.of(inventoryItem2));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId2))
        .thenReturn(Optional.of(inventoryItem2));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    assertDoesNotThrow(() -> service.createHandover(orderId, createDto));

    assertEquals(
        5.0,
        jobOrderMaterial.remainingAmount(),
        0.0001,
        "First material's open amount must be reduced from 10.0 to 5.0");
    assertEquals(
        0.0,
        jobOrderMaterial2.remainingAmount(),
        0.0001,
        "Second material's open amount must be reduced from 8.0 to 0.0");
    verify(inventoryItemRepository).delete(inventoryItem2);

    verify(inventoryItemRepository).save(inventoryItem);
    verify(jobOrderService, never()).completeJobOrderWithinTransaction(any());
  }

  @Test
  void createHandover_shouldSucceed_whenMultipleItemsHandedOver_andFirstItemFullyConsumed() {
    UUID inventoryId2 = UUID.randomUUID();
    UUID materialId2 = UUID.randomUUID();

    de.greluc.krt.profit.basetool.backend.catalogue.api.Material material2 =
        new de.greluc.krt.profit.basetool.backend.catalogue.api.Material();
    material2.setId(materialId2);

    de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial jobOrderMaterial2 =
        new de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial();
    jobOrderMaterial2.setQualityTier(
        de.greluc.krt.profit.basetool.backend.support.QualityTierFixtures.none());
    jobOrderMaterial2.setId(UUID.randomUUID());
    jobOrderMaterial2.setMaterial(material2);
    jobOrderMaterial2.setAmount(5.0);
    order.addMaterial(jobOrderMaterial2);

    InventoryItem inventoryItem2 = new InventoryItem();
    inventoryItem2.setId(inventoryId2);
    inventoryItem2.setMaterial(material2);
    inventoryItem2.setAmount(5.0);
    InventoryAllocations.addJobOrder(
        inventoryItem2, order.getId(), inventoryItem2.getAmount(), false);

    JobOrderHandoverItemCreateDto itemDto1 =
        new JobOrderHandoverItemCreateDto(inventoryId, 10.0, null, null);
    JobOrderHandoverItemCreateDto itemDto2 =
        new JobOrderHandoverItemCreateDto(inventoryId2, 3.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(), GIVER_ID, "swing-by", null, List.of(itemDto1, itemDto2));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(inventoryItemRepository.lockById(inventoryId2)).thenReturn(Optional.of(inventoryItem2));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId2))
        .thenReturn(Optional.of(inventoryItem2));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    assertDoesNotThrow(() -> service.createHandover(orderId, createDto));

    verify(inventoryItemRepository).delete(inventoryItem);

    assertEquals(2.0, inventoryItem2.getAmount());
    verify(inventoryItemRepository).save(inventoryItem2);
  }

  @Test
  void createHandover_shouldNotCompleteOrder_whenMaterialStillOpen() {
    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 4.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "HanSolo", null, List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    verify(jobOrderService, never()).updateJobOrderStatus(any(), any());
    assertEquals(6.0, jobOrderMaterial.remainingAmount(), 0.0001);
  }

  @Test
  void createHandover_shouldNotCompleteOrder_whenInventoryItemLinkedToOrder() {
    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 3.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "HanSolo", null, List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    verify(inventoryItemRepository).save(inventoryItem);
    verify(inventoryItemRepository, never()).delete(any());
    verify(inventoryItemRepository, never())
        .findAllForJobOrderAllocationRelease(org.mockito.ArgumentMatchers.anyCollection());
    verify(jobOrderService, never()).completeJobOrderWithinTransaction(any());
  }

  @Test
  void createHandover_shouldThrowException_whenItemDoesNotBelongToOrder() {
    JobOrder otherOrder = new JobOrder();
    otherOrder.setId(UUID.randomUUID());
    inventoryItem.removeJobOrderAllocationsIf(_ -> true);
    InventoryAllocations.addJobOrder(
        inventoryItem, otherOrder.getId(), inventoryItem.getAmount(), false);

    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 5.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "HanSolo", null, List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));

    BadRequestException ex =
        assertThrows(BadRequestException.class, () -> service.createHandover(orderId, createDto));
    assertEquals(JobOrderStockErrors.ITEM_NOT_LINKED_TO_ORDER, ex.getMessage());
  }

  @Test
  void createHandover_shouldThrowException_whenAmountExceedsRemainingAmount() {
    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 15.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "HanSolo", null, List.of(itemDto));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));

    BadRequestException ex =
        assertThrows(BadRequestException.class, () -> service.createHandover(orderId, createDto));
    assertTrue(
        ex.getMessage().equals(JobOrderStockErrors.INSUFFICIENT_STOCK),
        "Exception message must indicate amount exceeds available stock");
    verify(inventoryItemRepository, never()).save(any());
    verify(inventoryItemRepository, never()).delete(any());
  }

  @Test
  void createHandover_shouldCallCompleteJobOrderWithinTransaction_whenAllMaterialsHandedOver() {
    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 10.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "swing-by", null, List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    assertDoesNotThrow(() -> service.createHandover(orderId, createDto));

    verify(jobOrderService).completeJobOrderWithinTransaction(order);
    verify(jobOrderService, never()).updateJobOrderStatus(any(), any());
    verify(jobOrderRepository, times(2)).findById(orderId);
  }

  @Test
  void
      createHandover_shouldCompleteOrder_whenLastRemainingMaterialHandedOverAfterPreviousPartialHandover() {
    jobOrderMaterial.setAmount(4.0);
    inventoryItem.setAmount(4.0);
    inventoryItem.removeJobOrderAllocationsIf(_ -> true);
    InventoryAllocations.addJobOrder(inventoryItem, order.getId(), 4.0, false);

    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 4.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "swing-by", null, List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    assertDoesNotThrow(() -> service.createHandover(orderId, createDto));

    assertEquals(0.0, jobOrderMaterial.remainingAmount(), 0.0001);
    verify(jobOrderService).completeJobOrderWithinTransaction(order);
    verify(jobOrderService, never()).updateJobOrderStatus(any(), any());
    verify(jobOrderRepository, times(2)).findById(orderId);
  }

  @Test
  void createHandover_shouldThrowException_whenPieceMaterialHasDecimalAmount() {
    material.setQuantityType(QuantityType.PIECE);
    inventoryItem.setAmount(5.0);
    jobOrderMaterial.setAmount(5.0);

    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 2.5, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "HanSolo", null, List.of(itemDto));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));

    BadRequestException ex =
        assertThrows(BadRequestException.class, () -> service.createHandover(orderId, createDto));
    assertTrue(
        ex.getMessage().equals(JobOrderStockErrors.WHOLE_PIECE_REQUIRED),
        "Exception message must indicate that only integers are allowed for PIECE materials");
    verify(inventoryItemRepository, never()).save(any());
    verify(inventoryItemRepository, never()).delete(any());
  }

  @Test
  void createHandover_shouldSucceed_whenInventoryItemBelongsToForeignSquadron() {
    de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron squadronA =
        squadron(UUID.randomUUID(), null, "ALF");
    de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron squadronB =
        squadron(UUID.randomUUID(), null, "BRV");

    order.setResponsibleOrgUnit(squadronA);
    order.setRequestingOrgUnit(squadronA);
    inventoryItem.setOwningOrgUnit(squadronB);

    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 3.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(), GIVER_ID, "CrossSquadronHandler", "BRV", List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    assertEquals(7.0, inventoryItem.getAmount());
    assertEquals(7.0, jobOrderMaterial.remainingAmount());
    verify(inventoryItemRepository).save(inventoryItem);
    verify(jobOrderHandoverRepository).save(any(JobOrderHandover.class));
  }

  @Test
  void createHandover_emitsPerItemHandedOverAudit_andHandoverCreatedWithAutoCompletedFlag() {
    UUID inventoryId2 = UUID.randomUUID();
    UUID materialId2 = UUID.randomUUID();

    de.greluc.krt.profit.basetool.backend.catalogue.api.Material material2 =
        new de.greluc.krt.profit.basetool.backend.catalogue.api.Material();
    material2.setId(materialId2);

    de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial jobOrderMaterial2 =
        new de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial();
    jobOrderMaterial2.setQualityTier(
        de.greluc.krt.profit.basetool.backend.support.QualityTierFixtures.none());
    jobOrderMaterial2.setId(UUID.randomUUID());
    jobOrderMaterial2.setMaterial(material2);
    jobOrderMaterial2.setAmount(8.0);
    order.addMaterial(jobOrderMaterial2);

    InventoryItem inventoryItem2 = new InventoryItem();
    inventoryItem2.setId(inventoryId2);
    inventoryItem2.setMaterial(material2);
    inventoryItem2.setAmount(8.0);
    InventoryAllocations.addJobOrder(
        inventoryItem2, order.getId(), inventoryItem2.getAmount(), false);

    JobOrderHandoverItemCreateDto itemDto1 =
        new JobOrderHandoverItemCreateDto(inventoryId, 10.0, null, null);
    JobOrderHandoverItemCreateDto itemDto2 =
        new JobOrderHandoverItemCreateDto(inventoryId2, 8.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(
            Instant.now(), GIVER_ID, "HanSolo", null, List.of(itemDto1, itemDto2));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(inventoryItemRepository.lockById(inventoryId2)).thenReturn(Optional.of(inventoryItem2));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId2))
        .thenReturn(Optional.of(inventoryItem2));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    verify(auditService, times(2))
        .record(eq(InventoryAuditEventType.INVENTORY_HANDED_OVER), any(), any(), any(), any());
    ArgumentCaptor<CharSequence> detailsCaptor = ArgumentCaptor.forClass(CharSequence.class);
    verify(auditService)
        .record(
            eq(JobOrderAuditEventType.JOB_ORDER_HANDOVER_CREATED),
            eq(orderId),
            any(),
            any(),
            detailsCaptor.capture());
    String rendered = detailsCaptor.getValue().toString();
    assertTrue(rendered.contains("items=2"), "handover-created audit must carry the item count");
    assertTrue(
        rendered.contains("autoCompleted=true"),
        "a fully-fulfilling handover must flag autoCompleted=true");
    verify(jobOrderService).completeJobOrderWithinTransaction(order);
  }

  @Test
  void createHandover_handoverCreatedAudit_flagsAutoCompletedFalse_whenPartial() {
    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 4.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "HanSolo", null, List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    verify(auditService, times(1))
        .record(eq(InventoryAuditEventType.INVENTORY_HANDED_OVER), any(), any(), any(), any());
    ArgumentCaptor<CharSequence> detailsCaptor = ArgumentCaptor.forClass(CharSequence.class);
    verify(auditService)
        .record(
            eq(JobOrderAuditEventType.JOB_ORDER_HANDOVER_CREATED),
            eq(orderId),
            any(),
            any(),
            detailsCaptor.capture());
    String rendered = detailsCaptor.getValue().toString();
    assertTrue(rendered.contains("items=1"), "handover-created audit must carry the item count");
    assertTrue(
        rendered.contains("autoCompleted=false"),
        "a partial handover must flag autoCompleted=false");
    verify(jobOrderService, never()).completeJobOrderWithinTransaction(any());
  }

  @Test
  void createHandover_subEpsilonResidual_deletesRowAndUnlinksMaterial() {
    inventoryItem.setAmount(10.00003);
    jobOrderMaterial.setAmount(10.00003);
    inventoryItem.removeJobOrderAllocationsIf(_ -> true);
    InventoryAllocations.addJobOrder(inventoryItem, order.getId(), 10.00003, false);

    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 10.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "HanSolo", null, List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    verify(inventoryItemRepository).delete(inventoryItem);
    verify(inventoryItemRepository, never()).save(any());

    verify(auditService)
        .record(
            eq(InventoryAuditEventType.INVENTORY_HANDED_OVER),
            eq(inventoryId),
            any(),
            any(),
            argThat(d ->
                d != null
                    && d.toString().contains("depleted=true")
                    && d.toString().contains("remaining=0.0")));
  }

  @Test
  void createHandover_residualAboveEpsilon_savesRow_withoutDeleteOrUnlink() {
    inventoryItem.setAmount(10.0002);
    jobOrderMaterial.setAmount(50.0);
    inventoryItem.removeJobOrderAllocationsIf(_ -> true);
    InventoryAllocations.addJobOrder(inventoryItem, order.getId(), 10.0002, false);

    JobOrderHandoverItemCreateDto itemDto =
        new JobOrderHandoverItemCreateDto(inventoryId, 10.0, null, null);
    JobOrderHandoverCreateDto createDto =
        new JobOrderHandoverCreateDto(Instant.now(), GIVER_ID, "HanSolo", null, List.of(itemDto));

    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(inventoryItemRepository.lockById(inventoryId)).thenReturn(Optional.of(inventoryItem));
    org.mockito.Mockito.lenient()
        .when(inventoryItemRepository.findById(inventoryId))
        .thenReturn(Optional.of(inventoryItem));
    when(jobOrderHandoverRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    when(jobOrderHandoverMapper.toDto(any(JobOrderHandover.class)))
        .thenReturn(mock(JobOrderHandoverDto.class));

    service.createHandover(orderId, createDto);

    assertEquals(0.0002, inventoryItem.getAmount(), 1e-6);
    verify(inventoryItemRepository).save(inventoryItem);
    verify(inventoryItemRepository, never()).delete(any());
    verify(inventoryItemRepository, never())
        .findAllForJobOrderAllocationRelease(org.mockito.ArgumentMatchers.anyCollection());
    verify(auditService)
        .record(
            eq(InventoryAuditEventType.INVENTORY_HANDED_OVER),
            eq(inventoryId),
            any(),
            any(),
            argThat(d -> d != null && d.toString().contains("depleted=false")));
  }
}
