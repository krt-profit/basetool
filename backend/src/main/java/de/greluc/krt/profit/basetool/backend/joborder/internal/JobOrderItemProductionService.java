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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.InventoryAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.JobOrderAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedLocations;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityTypeRounding;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.inventory.api.BookInRule;
import de.greluc.krt.profit.basetool.backend.inventory.api.OrderMaterialScope;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockChangeReason;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockCommands;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockLot;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockRow;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderAuditLabel;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItem;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItemDto;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItemMaterial;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItemService;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderType;
import de.greluc.krt.profit.basetool.backend.joborder.api.ProductionAllocationException;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.kernel.Quality;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.scope.api.OrgUnitStampingService;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Books production ("Herstellung", REQ-ORDERS-025) against an ordered item line: records the
 * manufactured units, reduces the consumed linked inventory under a pessimistic lock and books the
 * produced units into the Lager (REQ-INV-032).
 *
 * <p>The consumption must exactly cover the line's snapshotted per-unit recipe scaled to the
 * amount, except for materials listed in {@code skippedMaterialIds}. A production booking never
 * completes the order.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class JobOrderItemProductionService {

  /**
   * Tolerance for comparing SCU quantities stored as {@code double}. Amounts are SCU-rounded to
   * three decimals at the persistence boundary, so a residual below this is floating-point noise
   * rather than a real over/under-coverage. Mirrors {@link JobOrderHandoverService}.
   */
  private static final double QUANTITY_EPSILON = 1e-4;

  private final JobOrderRepository jobOrderRepository;
  private final MaterialPromiseCoordinator materialPromises;
  private final JobOrderAccessPolicy accessPolicy;
  private final StockCommands stockCommands;
  private final JobOrderItemService jobOrderItemService;
  private final AuditRecorder auditRecorder;
  private final UserService userService;
  private final UserRepository userRepository;
  private final LocationRepository locationRepository;
  private final OrgUnitStampingService orgUnitStampingService;
  private final AuthHelperService authHelperService;
  private final EntityManager entityManager;

  /** The resolved physical destination used by both planning and the final stock booking. */
  private record ProductionDestination(
      User owner,
      @Nullable OrgUnit owningOrgUnit,
      Location location,
      boolean personal,
      boolean allocateToOrder) {}

  /** One snapshotted recipe row whose edits can leave the item-line version unchanged. */
  private record RecipeFact(UUID id, UUID material, UUID tier, int floor, Double quantity) {}

  /** The narrow production authority and recipe facts that must survive resource-lock waits. */
  private record ProductionSnapshot(
      JobOrderType type,
      de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderStatus status,
      @Nullable UUID responsible,
      @Nullable UUID originalProfit,
      @Nullable UUID gameItem,
      Integer amount,
      Integer manufactured,
      Integer delivered,
      Set<RecipeFact> recipe) {}

  /**
   * Snapshot of one consumed inventory row, captured before it is decremented or deleted so the
   * {@code INVENTORY_CONSUMED_BY_PRODUCTION} audit events can be emitted afterwards.
   *
   * @param itemId the source inventory row id
   * @param label the {@code material @ location} label
   * @param material the material name
   * @param amount the consumed amount
   * @param remaining the amount left afterwards (0 when depleted)
   * @param depleted whether the source row was removed
   */
  private record ConsumedItem(
      UUID itemId,
      String label,
      String material,
      double amount,
      double remaining,
      boolean depleted) {}

  /**
   * Books a production run against one item line: validates amount and consumption, reduces the
   * consumed inventory, increments {@code manufacturedAmount}, audits the booking and books the
   * produced units in at the {@code bookIn} target (REQ-INV-032). Materials in {@code
   * dto.skippedMaterialIds} are neither required nor consumed.
   *
   * @param jobOrderId the item order that owns the line
   * @param jobOrderItemId the item line being produced
   * @param dto the production payload
   * @return the refreshed item line with its new {@code manufacturedAmount} and version
   * @throws NotFoundException when the order, line, a consumed entry or the book-in owner or
   *     location is unknown
   * @throws BadRequestException when the order is not an item order, a consumed entry is invalid,
   *     or the book-in target is invalid
   * @throws ProductionAllocationException when the amount exceeds the remaining quantity or the
   *     consumption does not exactly cover the demand (422)
   * @throws AccessDeniedException when the caller may not book into the named member's inventory
   */
  @Transactional
  public JobOrderItemDto bookProduction(
      UUID jobOrderId, UUID jobOrderItemId, JobOrderItemProductionCreateDto dto) {
    assertMayBookInFor(dto.bookIn());

    final List<OrderMaterialScope> materialScopes =
        materialPromises.materialScopesOfOrder(jobOrderId);
    JobOrder jobOrder =
        Entities.require(
            jobOrderRepository.findById(jobOrderId), () -> "JobOrder not found: " + jobOrderId);
    accessPolicy.assertCanFulfill(jobOrder);

    if (jobOrder.getType() != JobOrderType.ITEM) {
      throw new BadRequestException("Job order " + jobOrderId + " is not an item order");
    }

    JobOrderItem line =
        Entities.require(
            jobOrder.getItems().stream().filter(i -> i.getId().equals(jobOrderItemId)).findFirst(),
            () -> "Item line " + jobOrderItemId + " does not belong to job order " + jobOrderId);

    OptimisticLock.checkRequired(
        line.getVersion(), dto.version(), JobOrderItem.class, jobOrderItemId);

    final int amount = dto.amount();
    final int remainingToManufacture = line.getAmount() - line.getManufacturedAmount();
    if (amount > remainingToManufacture) {
      throw ProductionAllocationException.amountExceedsRemaining(amount, remainingToManufacture);
    }

    final Set<UUID> skippedMaterials =
        dto.skippedMaterialIds() == null ? Set.of() : new HashSet<>(dto.skippedMaterialIds());

    Map<UUID, Double> demandByMaterial = new LinkedHashMap<>();
    final Map<UUID, Integer> floorByMaterial = new LinkedHashMap<>();
    final Set<UUID> skippedRequiredMaterials = new LinkedHashSet<>();
    for (JobOrderItemMaterial req : line.getMaterials()) {
      Material material = req.getMaterial();
      if (material == null) {
        continue;
      }
      if (req.getQualityTier() != null) {
        floorByMaterial.merge(material.getId(), req.getQualityTier().getMinQuality(), Math::max);
      }
      if (skippedMaterials.contains(material.getId())) {
        skippedRequiredMaterials.add(material.getId());
        continue;
      }
      double reqTotal = req.getRequiredQuantity() == null ? 0.0 : req.getRequiredQuantity();
      double demand =
          QuantityTypeRounding.roundForQuantityType(reqTotal * amount / line.getAmount(), material);
      demandByMaterial.merge(material.getId(), demand, Double::sum);
    }

    Map<UUID, Double> consumedByMaterial = new LinkedHashMap<>();
    for (JobOrderItemProductionConsumptionDto c : dto.consumption()) {
      consumedByMaterial.merge(c.materialId(), c.amount() == null ? 0.0 : c.amount(), Double::sum);
    }
    for (Map.Entry<UUID, Double> demand : demandByMaterial.entrySet()) {
      double consumed = consumedByMaterial.getOrDefault(demand.getKey(), 0.0);
      if (Math.abs(consumed - demand.getValue()) > QUANTITY_EPSILON) {
        throw ProductionAllocationException.demandMismatch(
            demand.getKey(), demand.getValue(), consumed);
      }
    }
    for (Map.Entry<UUID, Double> consumedEntry : consumedByMaterial.entrySet()) {
      if (!demandByMaterial.containsKey(consumedEntry.getKey())) {
        throw ProductionAllocationException.materialNotRequired(
            consumedEntry.getKey(), consumedEntry.getValue());
      }
    }

    ProductionDestination destination = resolveDestination(line, dto.bookIn());
    line = prepareProduction(jobOrder, line, dto, materialScopes, destination);

    final Integer orderDisplayId = jobOrder.getDisplayId();
    final List<ConsumedItem> consumedItems = new ArrayList<>();

    for (JobOrderItemProductionConsumptionDto c : dto.consumption()) {
      StockRow inventoryItem =
          Entities.require(
              stockCommands.lockRow(c.inventoryItemId()),
              () -> "Inventory item not found: " + c.inventoryItemId());

      stockCommands.requireRowVersion(c.inventoryItemId(), c.version());

      if (!inventoryItem.isEarmarkedForJobOrder(jobOrderId)) {
        throw new BadRequestException(JobOrderStockErrors.ITEM_NOT_LINKED_TO_ORDER);
      }
      if (inventoryItem.getMaterial() == null
          || !inventoryItem.getMaterial().getId().equals(c.materialId())) {
        throw new BadRequestException(
            "Consumed inventory entry does not hold the claimed material");
      }
      if (Quality.orMin(inventoryItem.getQuality())
          < floorByMaterial.getOrDefault(c.materialId(), Quality.MIN)) {
        throw new BadRequestException(JobOrderStockErrors.QUALITY_BELOW_FLOOR);
      }

      double consumed = c.amount() == null ? 0.0 : c.amount();
      if (consumed <= 0) {
        throw new BadRequestException("Consumption amount must be positive");
      }
      double orderSliceAmount = inventoryItem.jobOrderSliceAmount(jobOrderId);
      if (consumed > orderSliceAmount + QUANTITY_EPSILON) {
        throw ProductionAllocationException.overOrderSlice(
            c.materialId(), inventoryItem.getId(), consumed, orderSliceAmount);
      }
      if (consumed > inventoryItem.getAmount() + QUANTITY_EPSILON) {
        throw ProductionAllocationException.overStock(
            c.materialId(), inventoryItem.getId(), consumed, inventoryItem.getAmount());
      }
      QuantityType quantityType =
          inventoryItem.getMaterial() != null
              ? inventoryItem.getMaterial().getQuantityType()
              : null;
      if (quantityType == QuantityType.PIECE && consumed % 1 != 0) {
        throw new BadRequestException("Amount must be a whole number for PIECE materials");
      }

      final double remainingAmount = inventoryItem.getAmount() - consumed;
      boolean depleted = remainingAmount <= QUANTITY_EPSILON;
      String materialName =
          inventoryItem.getMaterial() != null ? inventoryItem.getMaterial().getName() : "—";
      String locationName =
          inventoryItem.getLocation() != null ? inventoryItem.getLocation().getName() : "—";
      consumedItems.add(
          new ConsumedItem(
              inventoryItem.getId(),
              materialName + " @ " + locationName,
              materialName,
              consumed,
              depleted ? 0.0 : remainingAmount,
              depleted));

      stockCommands.takeFromEarmarkedRow(
          inventoryItem.getId(), jobOrderId, consumed, null, StockChangeReason.PRODUCTION);
    }

    line.setManufacturedAmount(line.getManufacturedAmount() + amount);
    jobOrderRepository.flush();

    recordConsumedStock(consumedItems, orderDisplayId);
    auditRecorder.record(
        JobOrderAuditEventType.JOB_ORDER_PRODUCTION_BOOKED,
        jobOrderId,
        JobOrderAuditLabel.of(jobOrder.getDisplayId()),
        null,
        AuditDetails.of("item", jobOrderItemId)
            .with("amount", amount)
            .with("consumed", dto.consumption().size())
            .with("skipped", skippedRequiredMaterials.size()));

    bookProducedStockIn(jobOrder, line, amount, destination);
    materialPromises.reconcileOrder(jobOrderId);

    return Entities.require(
        jobOrderItemService.toItemDtos(jobOrder).stream()
            .filter(d -> d.id().equals(jobOrderItemId))
            .findFirst(),
        "Item line not found after production booking");
  }

  /**
   * Reports surviving stock reductions and audits each consumed row from its pre-consumption
   * snapshot.
   *
   * @param consumedItems the consumed stock snapshots in production order
   * @param orderDisplayId the order's display number, or null when unassigned
   */
  private void recordConsumedStock(
      @NotNull List<ConsumedItem> consumedItems, @Nullable Integer orderDisplayId) {
    for (ConsumedItem ci : consumedItems) {
      if (!ci.depleted()) {
        stockCommands.lowered(ci.itemId(), ci.remaining(), StockChangeReason.PRODUCTION);
      }
      auditRecorder.record(
          InventoryAuditEventType.INVENTORY_CONSUMED_BY_PRODUCTION,
          ci.itemId(),
          ci.label(),
          null,
          AuditDetails.of("source", "PRODUCTION")
              .with("jobOrder", "#" + orderDisplayId)
              .with("material", ci.material())
              .with("amount", ci.amount())
              .with("remaining", ci.remaining())
              .with("depleted", ci.depleted()));
    }
  }

  /**
   * Refuses a book-in into another member's inventory the caller may not write (REQ-INV-032,
   * REQ-SEC-005): a foreign {@code ownerUserId} requires {@link StockCommands#requireBookIn}, and a
   * {@code personal} book-in for someone else is always refused.
   *
   * <p>Checked on the requested id before any lookup; an absent {@code ownerUserId} means the
   * caller.
   *
   * @param bookIn the book-in target; never {@code null}
   * @throws AccessDeniedException when the caller may not write the named owner's inventory, or
   *     asks for a personal book-in on behalf of another member
   */
  private void assertMayBookInFor(@NotNull JobOrderItemProductionCreateDto.BookInDto bookIn) {
    stockCommands.requireBookIn(
        bookIn.ownerUserId(),
        authHelperService.currentUserId().orElse(null),
        false,
        Boolean.TRUE.equals(bookIn.personal()),
        BookInRule.production());
  }

  private JobOrderItem prepareProduction(
      JobOrder jobOrder,
      JobOrderItem line,
      JobOrderItemProductionCreateDto dto,
      List<OrderMaterialScope> materialScopes,
      ProductionDestination destination) {
    UUID jobOrderId = jobOrder.getId();
    final UUID jobOrderItemId = line.getId();
    final ProductionSnapshot planned = snapshot(jobOrder, line);
    stockCommands.prepareWritesRequiringSources(
        dto.consumption().stream()
            .map(JobOrderItemProductionConsumptionDto::inventoryItemId)
            .toList(),
        List.of(),
        List.of(
            new StockCommands.StockBookInScope(
                destination.owner().getId(),
                new StockLot(null, line.getGameItem(), destination.location(), null, false),
                destination.allocateToOrder() ? List.of(jobOrderId) : List.of(),
                destination.personal(),
                destination.owningOrgUnit() == null ? null : destination.owningOrgUnit().getId(),
                true)),
        materialScopes);
    jobOrderRepository.lockForScopedEdit(jobOrderId);
    entityManager.refresh(jobOrder);
    line =
        Entities.require(
            jobOrder.getItems().stream()
                .filter(item -> item.getId().equals(jobOrderItemId))
                .findFirst(),
            () -> "Item line " + jobOrderItemId + " does not belong to job order " + jobOrderId);
    entityManager.refresh(line);
    OptimisticLock.checkRequired(
        line.getVersion(), dto.version(), JobOrderItem.class, jobOrderItemId);
    ProductionDestination currentDestination = resolveDestination(line, dto.bookIn());
    if (!planned.equals(snapshot(jobOrder, line))
        || !sameDestination(destination, currentDestination)
        || !new HashSet<>(materialScopes)
            .equals(new HashSet<>(materialPromises.materialScopesOfOrder(jobOrderId)))) {
      throw new ObjectOptimisticLockingFailureException(JobOrderItem.class, jobOrderItemId);
    }
    accessPolicy.assertCanFulfill(jobOrder);
    assertMayBookInFor(dto.bookIn());

    return line;
  }

  private static ProductionSnapshot snapshot(JobOrder order, JobOrderItem line) {
    return new ProductionSnapshot(
        order.getType(),
        order.getStatus(),
        order.getResponsibleOrgUnit() == null ? null : order.getResponsibleOrgUnit().getId(),
        order.getOriginalProfitOrgUnitId(),
        line.getGameItem() == null ? null : line.getGameItem().getId(),
        line.getAmount(),
        line.getManufacturedAmount(),
        line.getDeliveredAmount(),
        line.getMaterials().stream()
            .map(requirement ->
                new RecipeFact(
                    requirement.getId(),
                    requirement.getMaterial().getId(),
                    requirement.getQualityTier().getId(),
                    requirement.getQualityTier().getMinQuality(),
                    requirement.getRequiredQuantity()))
            .collect(java.util.stream.Collectors.toUnmodifiableSet()));
  }

  private static boolean sameDestination(
      ProductionDestination planned, ProductionDestination current) {
    return planned.owner().getId().equals(current.owner().getId())
        && planned.location().getId().equals(current.location().getId())
        && Objects.equals(
            planned.owningOrgUnit() == null ? null : planned.owningOrgUnit().getId(),
            current.owningOrgUnit() == null ? null : current.owningOrgUnit().getId());
  }

  /**
   * Resolves the physical finished-stock destination before material, lot or row locks.
   *
   * @param line the produced item line supplying the stock row's game item
   * @param bookIn the book-in target; never {@code null}
   * @return the exact holder, owning pool and location of the finished stock
   * @throws NotFoundException when the book-in owner or location is unknown
   * @throws BadRequestException when {@code personal} is combined with the order earmark, the
   *     acting user cannot be resolved, the line has no game item, or the org-unit picker output is
   *     invalid
   */
  private ProductionDestination resolveDestination(
      JobOrderItem line, @NotNull JobOrderItemProductionCreateDto.BookInDto bookIn) {
    final boolean personal = Boolean.TRUE.equals(bookIn.personal());
    final boolean allocateToOrder = !Boolean.FALSE.equals(bookIn.allocateToOrder());
    if (personal && allocateToOrder) {
      throw new BadRequestException("Personal items cannot be assigned to a mission or job order");
    }
    if (line.getGameItem() == null) {
      throw new BadRequestException("Produced item line carries no game item to book in");
    }

    final User owner =
        bookIn.ownerUserId() != null
            ? Entities.require(userRepository.findById(bookIn.ownerUserId()), "User not found")
            : userService
                .getCurrentUser()
                .orElseThrow(() ->
                    new BadRequestException("No acting user to book the produced stock in for"));
    final Location location =
        OfferedLocations.require(
            locationRepository.findById(bookIn.locationId()), "Location not found");
    final OrgUnit owningOrgUnit =
        orgUnitStampingService.resolveOrgUnitForPickerOutputNullable(
            owner, bookIn.owningOrgUnitId());

    return new ProductionDestination(owner, owningOrgUnit, location, personal, allocateToOrder);
  }

  private void bookProducedStockIn(
      JobOrder jobOrder, JobOrderItem line, int amount, ProductionDestination destination) {
    stockCommands.bookInFromProduction(
        jobOrder.getId(),
        jobOrder.getDisplayId(),
        line.getGameItem(),
        amount,
        destination.owner(),
        destination.owningOrgUnit(),
        destination.location(),
        destination.personal(),
        destination.allocateToOrder());
  }
}
