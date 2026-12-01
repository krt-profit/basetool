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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.InventoryAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.JobOrderAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.inventory.api.OrderLinkedStockWriteObserver;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockChangeObserver;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockChangeReason;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryAllocations;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItem;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemConsumptionSource;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemRepository;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryOrderWrites;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryStockCommands;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItem;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItemHandover;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItemHandoverDto;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItemHandoverMapper;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderStatus;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderType;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.OrgUnitKind;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipQueryService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for {@link JobOrderItemHandoverService}: delivered-count increments, over-delivery
 * (capped at the manufactured-but-undelivered quantity, REQ-ORDERS-025) and foreign-line rejection,
 * the non-item-order guard, auto-completion when every line is fully delivered, and the best-effort
 * delivery-consumes-earmarked-item-stock step (REQ-ORDERS-030) — including the this-order-slice cap
 * (free rest / sibling order untouched), the per-game-item aggregation across lines, and the
 * stock-backed Materialbörse item-offer ratchet on a reduced row (REQ-MARKET-013/014).
 */
@ExtendWith({
  MockitoExtension.class,
  de.greluc.krt.profit.basetool.backend.support.InventoryWritePlanExtension.class
})
class JobOrderItemHandoverServiceTest {

  private static final UUID GIVER_ID = UUID.randomUUID();
  private static final String GIVER_HANDLE = "Chewie";

  @Mock private JobOrderResponsibilityGuard responsibilityGuard;

  @Mock private JobOrderRepository jobOrderRepository;
  @Mock private JobOrderItemFulfillmentGuard itemFulfillment;
  @Mock private JobOrderItemHandoverRepository jobOrderItemHandoverRepository;
  @Mock private JobOrderItemHandoverMapper jobOrderItemHandoverMapper;
  @Mock private InventoryItemRepository inventoryItemRepository;
  @Mock private StockChangeObserver offerRatchet;
  @Mock private JobOrderService jobOrderService;
  @Mock private UserService userService;
  @Mock private OrgUnitMembershipQueryService orgUnitMembershipQueryService;
  @Mock private OrgUnitRepository orgUnitRepository;
  @Mock private AuditService auditService;
  @Mock private JobOrderHandoverGivers givers;
  private JobOrderItemHandoverService service;
  private final Map<UUID, InventoryItem> sourceRows = new HashMap<>();

  private User giver;
  private UUID orderId;
  private UUID lineId;
  private UUID gameItemId;
  private JobOrder order;
  private JobOrderItem line;
  private GameItem gameItem;
  private Location location;

  @BeforeEach
  void setUp() {
    var promises = org.mockito.Mockito.mock(MaterialPromiseCoordinator.class);
    var commands =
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
    var itemReads = org.mockito.Mockito.mock(JobOrderItemRepository.class);
    lenient()
        .when(itemReads.handoverRequirements(any()))
        .thenAnswer(_ -> {
          order
              .getItems()
              .forEach(item -> {
                if (item.getVersion() == null) {
                  item.setVersion(0L);
                }
              });
          return order.getItems().stream()
              .map(item ->
                  new ItemHandoverRequirement(
                      item.getId(),
                      item.getVersion(),
                      item.getGameItem() == null ? null : item.getGameItem().getId(),
                      item.getAmount(),
                      item.getManufacturedAmount(),
                      item.getDeliveredAmount()))
              .sorted(java.util.Comparator.comparing(ItemHandoverRequirement::id))
              .toList();
        });
    service =
        new JobOrderItemHandoverService(
            jobOrderRepository,
            itemFulfillment,
            promises,
            org.mockito.Mockito.mock(JobOrderAccessPolicy.class),
            jobOrderItemHandoverRepository,
            jobOrderItemHandoverMapper,
            commands,
            new ItemHandoverPlanner(
                itemReads,
                org.mockito.Mockito.mock(
                    de.greluc.krt.profit.basetool.backend.inventory.api.StockReads.class),
                commands,
                jobOrderRepository,
                org.mockito.Mockito.mock(jakarta.persistence.EntityManager.class),
                responsibilityGuard,
                promises),
            jobOrderService,
            userService,
            orgUnitMembershipQueryService,
            orgUnitRepository,
            auditService,
            givers);
    orderId = UUID.randomUUID();
    lineId = UUID.randomUUID();
    gameItemId = UUID.randomUUID();

    gameItem = new GameItem();
    gameItem.setId(gameItemId);
    gameItem.setName("Ballista");
    location = new Location();
    location.setName("Port Olisar");

    line =
        JobOrderItem.builder()
            .id(lineId)
            .gameItem(gameItem)
            .amount(5)
            .deliveredAmount(0)
            .manufacturedAmount(5)
            .build();
    order =
        JobOrder.builder().id(orderId).type(JobOrderType.ITEM).status(JobOrderStatus.OPEN).build();
    order.addItem(line);

    giver = new User();
    giver.setId(GIVER_ID);
    giver.setUsername("chewie");
    giver.setDisplayName(GIVER_HANDLE);
    lenient()
        .when(givers.require(order, GIVER_ID))
        .thenReturn(new JobOrderHandoverGivers.Giver(giver, GIVER_HANDLE));
    lenient().when(userService.getCurrentUser()).thenReturn(Optional.empty());
    lenient()
        .when(jobOrderItemHandoverRepository.save(any(JobOrderItemHandover.class)))
        .thenAnswer(inv -> inv.getArgument(0));
    lenient()
        .when(
            inventoryItemRepository.findItemConsumptionFacts(
                any(UUID.class), org.mockito.ArgumentMatchers.anyCollection()))
        .thenReturn(List.of());
    lenient()
        .when(inventoryItemRepository.lockById(any(UUID.class)))
        .thenAnswer(invocation ->
            Optional.ofNullable(sourceRows.get(invocation.getArgument(0, UUID.class))));

    lenient()
        .when(jobOrderItemHandoverMapper.toDto(any(JobOrderItemHandover.class)))
        .thenReturn(
            new JobOrderItemHandoverDto(
                UUID.randomUUID(),
                orderId,
                Instant.parse("2026-01-01T00:00:00Z"),
                "Giver",
                "recipient",
                null,
                null,
                List.of(),
                0L));
  }

  /**
   * Builds a game-item stock row earmarked to {@link #order} — an entry stocking {@code amount}
   * whole units with an {@code earmark}-unit job-order slice for this order, mirroring the shape
   * the production book-in creates (REQ-INV-032).
   *
   * @param amount the row's total stock
   * @param earmark the whole units earmarked to this order
   * @return the earmarked game-item row
   */
  private InventoryItem itemRow(double amount, double earmark) {
    InventoryItem row = new InventoryItem();
    row.setId(UUID.randomUUID());
    row.setGameItem(gameItem);
    row.setLocation(location);
    row.setAmount(amount);
    InventoryAllocations.addJobOrder(row, order.getId(), earmark, false);
    return row;
  }

  @Test
  void createItemHandoverIncrementsDeliveredAndDoesNotCompleteWhenPartiallyDelivered() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));

    service.createItemHandover(orderId, payload(lineId, 2));

    assertThat(line.getDeliveredAmount()).isEqualTo(2);
    verify(jobOrderItemHandoverRepository).save(any(JobOrderItemHandover.class));
    verify(jobOrderService, never()).completeJobOrderWithinTransaction(any());
  }

  @Test
  void createItemHandoverCompletesOrderWhenAllLinesFullyDelivered() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));

    service.createItemHandover(orderId, payload(lineId, 5));

    assertThat(line.getDeliveredAmount()).isEqualTo(5);
    verify(jobOrderService).completeJobOrderWithinTransaction(order);
  }

  @Test
  void createItemHandoverRejectsOverDelivery() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));

    assertThatThrownBy(() -> service.createItemHandover(orderId, payload(lineId, 6)))
        .isInstanceOf(BadRequestException.class)
        .hasMessage(JobOrderStockErrors.INSUFFICIENT_MANUFACTURED_ITEMS);
    assertThat(line.getDeliveredAmount()).isZero();
  }

  @Test
  void createItemHandoverRejectsDeliveryBeyondManufactured() {
    line.setManufacturedAmount(2);
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));

    assertThatThrownBy(() -> service.createItemHandover(orderId, payload(lineId, 3)))
        .isInstanceOf(BadRequestException.class)
        .hasMessage(JobOrderStockErrors.INSUFFICIENT_MANUFACTURED_ITEMS);
    assertThat(line.getDeliveredAmount()).isZero();
  }

  @Test
  void createItemHandoverRejectsEntryForForeignLine() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));

    assertThatThrownBy(() -> service.createItemHandover(orderId, payload(UUID.randomUUID(), 1)))
        .isInstanceOf(BadRequestException.class)
        .hasMessage(JobOrderStockErrors.FOREIGN_ITEM_LINE);
  }

  @Test
  void createItemHandoverRejectsNonItemOrder() {
    JobOrder materialOrder = JobOrder.builder().type(JobOrderType.MATERIAL).build();
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(materialOrder));

    assertThatThrownBy(() -> service.createItemHandover(orderId, payload(lineId, 1)))
        .isInstanceOf(BadRequestException.class)
        .hasMessage(JobOrderStockErrors.ITEM_ORDER_REQUIRED);
  }

  /**
   * The item handover names the member who handed it over with their handle snapshot, and the audit
   * event targets that member (REQ-ORDERS-079).
   */
  @Test
  void createItemHandoverStampsTheHandingOverMemberAndAuditsThemAsTarget() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));

    service.createItemHandover(orderId, payload(lineId, 2));

    ArgumentCaptor<JobOrderItemHandover> saved =
        ArgumentCaptor.forClass(JobOrderItemHandover.class);
    verify(jobOrderItemHandoverRepository).save(saved.capture());
    assertThat(saved.getValue().getHandingOverUser()).isSameAs(giver);
    assertThat(saved.getValue().getHandingOverHandle()).isEqualTo(GIVER_HANDLE);
    assertThat(saved.getValue().getRecipientHandle()).isEqualTo("recipient");
    verify(auditService)
        .record(
            eq(JobOrderAuditEventType.JOB_ORDER_ITEM_HANDOVER_CREATED),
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
  void createItemHandoverRecordsOnlyAStaffelAsTheExecutingUnit(OrgUnitKind kind) {
    OrgUnit unit = OrgUnitFixtures.unit(kind, UUID.randomUUID());
    User executor = new User();
    executor.setId(UUID.randomUUID());
    when(userService.getCurrentUser()).thenReturn(Optional.of(executor));
    when(orgUnitMembershipQueryService.findExecutingStaffelForOrder(eq(executor.getId()), any()))
        .thenReturn(Optional.of(unit.getId()));
    when(orgUnitRepository.findById(unit.getId())).thenReturn(Optional.of(unit));
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));

    service.createItemHandover(orderId, payload(lineId, 2));

    ArgumentCaptor<JobOrderItemHandover> saved =
        ArgumentCaptor.forClass(JobOrderItemHandover.class);
    verify(jobOrderItemHandoverRepository).save(saved.capture());
    assertThat(saved.getValue().getExecutingUser()).isSameAs(executor);
    assertThat(saved.getValue().getExecutingSquadron())
        .isSameAs(kind == OrgUnitKind.SQUADRON ? unit : null);
  }

  /**
   * A handing-over member outside the processing unit fails the item handover before any delivered
   * count, stock row or record is touched (REQ-ORDERS-079).
   */
  @Test
  void createItemHandoverRejectsAGiverOutsideTheProcessingUnitBeforeAnyChange() {
    UUID outsider = UUID.randomUUID();
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    when(givers.require(order, outsider))
        .thenThrow(new BadRequestException(JobOrderStockErrors.HANDING_OVER_NOT_MEMBER));
    JobOrderItemHandoverCreateDto dto =
        new JobOrderItemHandoverCreateDto(
            Instant.parse("2026-01-01T00:00:00Z"),
            outsider,
            "recipient",
            List.of(new JobOrderItemHandoverEntryCreateDto(lineId, 2)));

    assertThatThrownBy(() -> service.createItemHandover(orderId, dto))
        .isInstanceOf(BadRequestException.class)
        .hasMessage(JobOrderStockErrors.HANDING_OVER_NOT_MEMBER);
    assertThat(line.getDeliveredAmount()).isZero();
    verifyNoInteractions(
        inventoryItemRepository,
        offerRatchet,
        responsibilityGuard,
        jobOrderItemHandoverRepository,
        jobOrderService,
        auditService);
  }

  @Test
  void createItemHandoverConsumesEarmarkedItemStockDeletingDepletedRow() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    InventoryItem row = itemRow(5.0, 5.0);
    UUID rowId = row.getId();
    stockRows(row);

    service.createItemHandover(orderId, payload(lineId, 5));

    assertThat(line.getDeliveredAmount()).isEqualTo(5);
    verify(inventoryItemRepository).delete(row);
    verify(inventoryItemRepository, never()).save(any(InventoryItem.class));
    verify(auditService)
        .record(
            eq(InventoryAuditEventType.INVENTORY_HANDED_OVER), eq(rowId), any(), isNull(), any());
  }

  @Test
  void createItemHandoverPartiallyConsumesLeavingRemainderEarmarked() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    InventoryItem row = itemRow(5.0, 5.0);
    stockRows(row);

    service.createItemHandover(orderId, payload(lineId, 3));

    assertThat(row.getAmount()).isEqualTo(2.0);
    var slice = InventoryAllocations.jobOrderSlice(row, orderId);
    assertThat(slice).isNotNull();
    assertThat(slice.getAmount()).isEqualTo(2.0);
    verify(inventoryItemRepository).save(row);
    verify(inventoryItemRepository, never()).delete(any(InventoryItem.class));
  }

  @Test
  void createItemHandoverBestEffortDeliversLegacyLineWithoutEarmarkedStock() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));

    service.createItemHandover(orderId, payload(lineId, 4));

    assertThat(line.getDeliveredAmount()).isEqualTo(4);
    verify(inventoryItemRepository, never()).delete(any(InventoryItem.class));
    verify(inventoryItemRepository, never()).save(any(InventoryItem.class));
    verify(auditService, never())
        .record(eq(InventoryAuditEventType.INVENTORY_HANDED_OVER), any(), any(), any(), any());
  }

  @Test
  void createItemHandoverBestEffortConsumesPartialStockAndStillDeliversTheRest() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    InventoryItem row = itemRow(2.0, 2.0);
    stockRows(row);

    service.createItemHandover(orderId, payload(lineId, 5));

    assertThat(line.getDeliveredAmount()).isEqualTo(5);
    verify(inventoryItemRepository).delete(row);
  }

  @Test
  void createItemHandoverConsumesMultipleRowsOldestFirst() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    InventoryItem older = itemRow(3.0, 3.0);
    InventoryItem newer = itemRow(3.0, 3.0);
    stockRows(older, newer);

    service.createItemHandover(orderId, payload(lineId, 4));

    verify(inventoryItemRepository).delete(older);
    assertThat(newer.getAmount()).isEqualTo(2.0);
    verify(inventoryItemRepository).save(newer);
    verify(inventoryItemRepository, never()).delete(newer);
  }

  @Test
  void createItemHandoverConsumingMultipleRowsCompletesOrderWithoutRefetch() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    InventoryItem r1 = itemRow(3.0, 3.0);
    InventoryItem r2 = itemRow(2.0, 2.0);
    stockRows(r1, r2);

    service.createItemHandover(orderId, payload(lineId, 5));

    assertThat(line.getDeliveredAmount()).isEqualTo(5);
    verify(jobOrderService, times(1)).completeJobOrderWithinTransaction(order);
    verify(jobOrderRepository, times(1)).findById(orderId);
    verify(inventoryItemRepository).delete(r1);
    verify(inventoryItemRepository).delete(r2);
  }

  @Test
  void createItemHandoverDrawsOnlyThisOrdersSliceLeavingTheFreeRest() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    InventoryItem row = itemRow(5.0, 3.0);
    stockRows(row);

    service.createItemHandover(orderId, payload(lineId, 5));

    assertThat(line.getDeliveredAmount()).isEqualTo(5);
    assertThat(row.getAmount()).isEqualTo(2.0);
    assertThat(InventoryAllocations.jobOrderSlice(row, orderId)).isNull();
    verify(inventoryItemRepository).save(row);
    verify(inventoryItemRepository, never()).delete(any(InventoryItem.class));
  }

  @Test
  void createItemHandoverLeavesASiblingOrdersEarmarkSliceUntouched() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    UUID siblingOrderId = UUID.randomUUID();
    JobOrder siblingOrder = JobOrder.builder().id(siblingOrderId).type(JobOrderType.ITEM).build();
    InventoryItem row = itemRow(5.0, 3.0);
    InventoryAllocations.addJobOrder(row, siblingOrder.getId(), 2.0, false);
    stockRows(row);

    service.createItemHandover(orderId, payload(lineId, 5));

    assertThat(row.getAmount()).isEqualTo(2.0);
    assertThat(InventoryAllocations.jobOrderSlice(row, orderId)).isNull();
    var siblingSlice = InventoryAllocations.jobOrderSlice(row, siblingOrderId);
    assertThat(siblingSlice).isNotNull();
    assertThat(siblingSlice.getAmount()).isEqualTo(2.0);
    verify(inventoryItemRepository).save(row);
    verify(inventoryItemRepository, never()).delete(any(InventoryItem.class));
  }

  @Test
  void createItemHandoverAggregatesTwoLinesOfTheSameGameItemIntoOneEarmarkDraw() {
    UUID secondLineId = UUID.randomUUID();
    JobOrderItem secondLine =
        JobOrderItem.builder()
            .id(secondLineId)
            .gameItem(gameItem)
            .amount(2)
            .deliveredAmount(0)
            .manufacturedAmount(2)
            .build();
    order.addItem(secondLine);
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    InventoryItem row = itemRow(5.0, 5.0);
    stockRows(row);

    service.createItemHandover(
        orderId,
        new JobOrderItemHandoverCreateDto(
            Instant.parse("2026-01-01T00:00:00Z"),
            GIVER_ID,
            "recipient",
            List.of(
                new JobOrderItemHandoverEntryCreateDto(lineId, 3),
                new JobOrderItemHandoverEntryCreateDto(secondLineId, 2))));

    assertThat(line.getDeliveredAmount()).isEqualTo(3);
    assertThat(secondLine.getDeliveredAmount()).isEqualTo(2);
    verify(inventoryItemRepository).delete(row);
  }

  @Test
  void createItemHandoverRatchetsAStockBackedItemOfferOnTheReducedRow() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    InventoryItem row = itemRow(5.0, 5.0);
    UUID rowId = row.getId();
    stockRows(row);

    service.createItemHandover(orderId, payload(lineId, 3));

    verify(offerRatchet).lower(rowId, 2.0, StockChangeReason.HANDOVER);
  }

  @Test
  void createItemHandoverDoesNotClampAnItemOfferForADepletedRow() {
    when(jobOrderRepository.findById(orderId)).thenReturn(Optional.of(order));
    InventoryItem row = itemRow(5.0, 5.0);
    stockRows(row);

    service.createItemHandover(orderId, payload(lineId, 5));

    verify(inventoryItemRepository).delete(row);
    verify(offerRatchet).beforeDelete(List.of(row.getId()), StockChangeReason.HANDOVER);
    verify(offerRatchet, never()).lower(any(UUID.class), anyDouble(), any());
  }

  /** Adapts the existing real stock fixtures to scalar source facts and named-row lookups. */
  private void stockRows(InventoryItem... rows) {
    for (InventoryItem row : rows) {
      sourceRows.put(row.getId(), row);
    }
    when(inventoryItemRepository.findItemConsumptionFacts(
            org.mockito.ArgumentMatchers.eq(orderId), org.mockito.ArgumentMatchers.anyCollection()))
        .thenAnswer(_ ->
            List.of(rows).stream()
                .map(row -> {
                  var slice = InventoryAllocations.jobOrderSlice(row, orderId);
                  return new ConsumptionFact(
                      row.getId(),
                      row.getGameItem().getId(),
                      row.getAmount(),
                      slice == null || slice.getAmount() == null ? 0.0 : slice.getAmount(),
                      row.getVersion(),
                      row.getCreatedAt());
                })
                .toList());
  }

  /** Scalar facts adapted from a real existing fixture row without invented stock identities. */
  private record ConsumptionFact(
      UUID rowId,
      UUID gameItemId,
      Double amount,
      Double sliceAmount,
      @Nullable Long version,
      @Nullable Instant createdAt)
      implements InventoryItemConsumptionSource {
    @Override
    public UUID getRowId() {
      return rowId;
    }

    @Override
    public UUID getGameItemId() {
      return gameItemId;
    }

    @Override
    public Double getAmount() {
      return amount;
    }

    @Override
    public Double getSliceAmount() {
      return sliceAmount;
    }

    @Override
    public @Nullable Long getVersion() {
      return version;
    }

    @Override
    public @Nullable Instant getCreatedAt() {
      return createdAt;
    }
  }

  private static JobOrderItemHandoverCreateDto payload(UUID jobOrderItemId, int amount) {
    return new JobOrderItemHandoverCreateDto(
        Instant.parse("2026-01-01T00:00:00Z"),
        GIVER_ID,
        "recipient",
        List.of(new JobOrderItemHandoverEntryCreateDto(jobOrderItemId, amount)));
  }
}
