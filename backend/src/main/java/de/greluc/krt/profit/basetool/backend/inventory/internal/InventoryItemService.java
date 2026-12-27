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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedLocations;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredGameItemException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredMaterialException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SelectableGameItems;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SelectableMaterials;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.inventory.api.BookInRule;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryBatchEntryException;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryItemDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryProperties;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockCommands;
import de.greluc.krt.profit.basetool.backend.kernel.AppException;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.kernel.ScuAmounts;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.scope.api.OrgUnitStampingService;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inventory-item facade for the squadron's physical stock, used by {@code InventoryItemController}
 * and the material-collection and craftability callers.
 *
 * <p>Every delegating write carries its own {@code @Transactional}, so the read-write transaction
 * opens here. The facade implements the create and note writes; reads and aggregations delegate to
 * {@link InventoryAggregationService}, earmark writes to {@link InventoryAllocationService} and
 * checkout writes to {@link InventoryCheckoutService}.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InventoryItemService {

  private final InventoryOrderWrites orderWrites;
  private final InventoryItemRepository inventoryItemRepository;
  private final UserRepository userRepository;
  private final SelectableMaterials selectableMaterials;
  private final GameItemRepository gameItemRepository;
  private final SelectableGameItems selectableGameItems;
  private final LocationRepository locationRepository;
  private final InventoryItemMapper inventoryItemMapper;
  private final RequestScopeResolver requestScopeResolver;
  private final OrgUnitStampingService orgUnitStampingService;
  private final StockCommands stockCommands;
  private final AuditRecorder auditRecorder;
  private final InventoryAggregationService inventoryAggregationService;
  private final InventoryAllocationService inventoryAllocationService;
  private final InventoryCheckoutService inventoryCheckoutService;
  private final InventoryProperties inventoryProperties;
  private final InventoryProvisionRecorder provisionRecorder;

  /**
   * Aggregated per-material inventory view — used by the squadron-wide inventory page.
   *
   * @param pageable page request
   * @return paged aggregated DTOs (material + total amount + average quality)
   */
  public Page<AggregatedInventoryDto> getAggregatedInventory(Pageable pageable) {
    return inventoryAggregationService.getAggregatedInventory(pageable);
  }

  /**
   * Lists every inventory row of one material for the drilldown page.
   *
   * @param materialId material to drill into
   * @param pageable page request
   * @return paged inventory items (excludes personal items)
   * @throws NotFoundException when the material id is unknown
   */
  public Page<InventoryItemDto> getInventoryByMaterial(UUID materialId, Pageable pageable) {
    return inventoryAggregationService.getInventoryByMaterial(materialId, pageable);
  }

  /**
   * Lists the user's inventory rows, excluding personal items.
   *
   * @param userId owner id
   * @param pageable page request
   * @return paged inventory items owned by the user
   */
  public Page<InventoryItemDto> getUserInventory(UUID userId, Pageable pageable) {
    return inventoryAggregationService.getUserInventory(userId, pageable);
  }

  /**
   * Unfiltered convenience overload for {@link #getMyAggregatedInventory(UUID, LagerFilter)}.
   *
   * @param userId owner id
   * @return aggregated items grouped by material
   */
  public List<GroupedInventoryDto> getMyAggregatedInventory(UUID userId) {
    return inventoryAggregationService.getMyAggregatedInventory(userId);
  }

  /**
   * Aggregates the user's stock filtered only by job order and mission.
   *
   * @param userId owner id
   * @param jobOrderIds optional job order filter
   * @param missionIds optional mission filter
   * @return aggregated items
   */
  public List<GroupedInventoryDto> getMyAggregatedInventory(
      UUID userId, List<UUID> jobOrderIds, List<UUID> missionIds) {
    return inventoryAggregationService.getMyAggregatedInventory(userId, jobOrderIds, missionIds);
  }

  /**
   * Aggregates the user's shared and personal stock with the given material, quality, job-order and
   * mission filters.
   *
   * @param userId owner id
   * @param materialIds optional material filter
   * @param minQuality optional min-quality filter
   * @param jobOrderIds optional job order filter
   * @param missionIds optional mission filter
   * @return aggregated items
   * @throws NotFoundException when the user id is unknown
   */
  public List<GroupedInventoryDto> getMyAggregatedInventory(
      UUID userId,
      List<UUID> materialIds,
      Integer minQuality,
      List<UUID> jobOrderIds,
      List<UUID> missionIds) {
    return inventoryAggregationService.getMyAggregatedInventory(
        userId, materialIds, minQuality, jobOrderIds, missionIds);
  }

  /**
   * Aggregates the user's stock with the full filter surface into the {@code /grouped} shape.
   *
   * @param userId owner id
   * @param filter the Lager filters
   * @return aggregated items
   * @throws NotFoundException when the user id is unknown
   */
  public List<GroupedInventoryDto> getMyAggregatedInventory(
      UUID userId, @NotNull LagerFilter filter) {
    return inventoryAggregationService.getMyAggregatedInventory(userId, filter);
  }

  /**
   * Returns the ids of every material entry the user owns that matches the {@link
   * #getMyAggregatedInventory(UUID, LagerFilter)} filters, unpaginated, for the "Mein Lager"
   * select-all (REQ-INV-034).
   *
   * @param userId owner id
   * @param filter the Lager filters
   * @return the matching entry ids, in creation order
   * @throws NotFoundException when the user id is unknown
   */
  public List<UUID> getMyEntryIds(UUID userId, @NotNull LagerFilter filter) {
    return inventoryAggregationService.getMyEntryIds(userId, filter);
  }

  /**
   * Aggregates squadron-wide stock by material and quality only; see {@link
   * #getAllAggregatedInventory(LagerFilter)}.
   *
   * @param materialIds optional material filter
   * @param minQuality optional min-quality filter
   * @return aggregated squadron-wide items
   */
  public List<GroupedInventoryDto> getAllAggregatedInventory(
      List<UUID> materialIds, Integer minQuality) {
    return inventoryAggregationService.getAllAggregatedInventory(materialIds, minQuality);
  }

  /**
   * Aggregates squadron-wide stock across all users with the full filter surface.
   *
   * @param filter the Lager filters; the personal flags do not apply
   * @return aggregated items grouped by material
   */
  public List<GroupedInventoryDto> getAllAggregatedInventory(@NotNull LagerFilter filter) {
    return inventoryAggregationService.getAllAggregatedInventory(filter);
  }

  /**
   * Pages the entries of one of the caller's own stacks, oldest first. {@code null} job-order,
   * mission or org-unit arguments match rows where that association is {@code null}.
   *
   * @param userId the calling owner whose stack to drill into
   * @param materialId the stack's material
   * @param locationId the stack's storage location
   * @param quality the stack's quality grade, or {@code null}
   * @param personal whether the stack is private stock ({@code null} means {@code false})
   * @param stolen whether the stack holds stock marked „gestohlen" ({@code null} means {@code
   *     false})
   * @param owningOrgUnitId the stack's owning org-unit pool id, or {@code null}
   * @param pageable the page request (sorting is forced oldest-first)
   * @return one page of the stack's entries
   */
  public Page<InventoryItemDto> getMyStackEntries(
      UUID userId,
      UUID materialId,
      UUID locationId,
      Integer quality,
      Boolean personal,
      Boolean stolen,
      UUID owningOrgUnitId,
      Pageable pageable) {
    return inventoryAggregationService.getMyStackEntries(
        userId, materialId, locationId, quality, personal, stolen, owningOrgUnitId, pageable);
  }

  /**
   * Pages the entries of one squadron-wide stack, oldest first, within the caller's org-unit scope.
   * {@code null} job-order, mission or org-unit arguments match rows where that association is
   * {@code null}.
   *
   * @param materialId the stack's material
   * @param userId the stack's owning user
   * @param locationId the stack's storage location
   * @param quality the stack's quality grade, or {@code null}
   * @param stolen whether the stack holds stock marked „gestohlen" ({@code null} means {@code
   *     false})
   * @param owningOrgUnitId the stack's owning org-unit pool id, or {@code null}
   * @param pageable the page request (sorting is forced oldest-first)
   * @return one page of the stack's entries
   */
  public Page<InventoryItemDto> getAllStackEntries(
      UUID materialId,
      UUID userId,
      UUID locationId,
      Integer quality,
      Boolean stolen,
      UUID owningOrgUnitId,
      Pageable pageable) {
    return inventoryAggregationService.getAllStackEntries(
        materialId, userId, locationId, quality, stolen, owningOrgUnitId, pageable);
  }

  /**
   * Pages squadron-wide inventory filtered by material and quality only.
   *
   * @param materialIds optional material filter
   * @param minQuality optional min-quality filter
   * @param pageable page request
   * @return paged inventory items
   */
  public Page<InventoryItemDto> getAllInventory(
      List<UUID> materialIds, Integer minQuality, Pageable pageable) {
    return inventoryAggregationService.getAllInventory(materialIds, minQuality, pageable);
  }

  /**
   * Pages squadron-wide inventory, one row per {@code InventoryItem}, with optional filters.
   *
   * @param filter the Lager filters
   * @param pageable page request
   * @return paged inventory items
   */
  public Page<InventoryItemDto> getAllInventory(
      @NotNull LagerFilter filter, @NotNull Pageable pageable) {
    return inventoryAggregationService.getAllInventory(filter, pageable);
  }

  /**
   * Lists the inventory items linked to a mission within the caller's scope, for the mission-detail
   * "Lagereinträge" table: an unpinned admin sees every row; anyone else the pinned unit's rows or,
   * without a pin, the rows of the units their memberships and their Logistician grant reach.
   *
   * @param missionId the mission whose linked inventory to list
   * @return the mission's inventory items in the caller's scope (empty when none)
   */
  @Transactional(readOnly = true)
  public List<InventoryItemDto> getMissionInventory(UUID missionId) {
    ScopePredicate scope = requestScopeResolver.currentScopePredicateGranting(Roles.LOGISTICIAN);
    return inventoryItemRepository
        .findByMissionIdScoped(
            missionId, scope.adminAllScope(), scope.activeOrgUnitId(), scope.memberOrgUnitIds())
        .stream()
        .map(inventoryItemMapper::toDto)
        .toList();
  }

  /**
   * Creates an inventory item, resolving all referenced ids. Exactly one of {@code materialId} /
   * {@code gameItemId} is set (REQ-INV-029).
   *
   * <p>A job-order link requires the material to be required by the order (REQ-ORDERS-018) or the
   * game item to be requested by an ITEM order (REQ-INV-031); game-item rows may not reference a
   * mission.
   *
   * @throws NotFoundException when any referenced id is unknown
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BadRequestException when the job-order
   *     requirement, catalog-kind or quality rules are violated, or a game-item row names a mission
   * @throws RetiredGameItemException when the game item is retired or unobtainable
   * @throws RetiredMaterialException when the material is not selectable (REQ-P4K-013)
   */
  @Transactional
  public InventoryItemDto createInventoryItem(
      @NotNull InventoryItemCreateDto dto, UUID currentUserId) {
    return inventoryItemMapper.toDto(
        write(assembleBookIn(dto, currentUserId, selectableGameItems::require)));
  }

  /**
   * Books several entries in one transaction (REQ-INV-073), each exactly as {@link
   * #createInventoryItem} books a single one; a refused entry rolls the whole booking back.
   *
   * <p>Every entry is checked and resolved first, then the destinations of all of them are locked
   * in one plan before the first is written.
   *
   * @param batch the entries in the order the member entered them
   * @param currentUserId the authenticated caller
   * @return the entries that hold the stock afterwards, merged or new, in the order of the batch
   * @throws InventoryBatchEntryException naming the first refused entry and carrying its refusal
   */
  @Transactional
  public List<InventoryItemDto> createInventoryItems(
      @NotNull InventoryItemBatchCreateDto batch, UUID currentUserId) {
    List<InventoryItemCreateDto> entries = batch.items();
    orderWrites.lockEligibility();
    Map<UUID, GameItem> items =
        selectableGameItems.holdAll(
            entries.stream()
                .map(InventoryItemCreateDto::gameItemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
    List<PendingBookIn> pending = new ArrayList<>(entries.size());
    for (int index = 0; index < entries.size(); index++) {
      InventoryItemCreateDto entry = entries.get(index);
      pending.add(
          onEntry(
              index,
              () ->
                  assembleBookIn(
                      entry, currentUserId, id -> selectableGameItems.requireHeld(items, id))));
    }
    orderWrites.prepareWrites(
        List.of(), pending.stream().map(PendingBookIn::scope).toList(), List.of());
    List<InventoryItemDto> created = new ArrayList<>(pending.size());
    for (int index = 0; index < pending.size(); index++) {
      PendingBookIn entry = pending.get(index);
      created.add(onEntry(index, () -> inventoryItemMapper.toDto(write(entry))));
    }
    return created;
  }

  /**
   * Runs one step of a batch entry and names the entry in its refusal.
   *
   * @param index the zero-based position of the entry in the batch
   * @param step the step
   * @param <T> the result of the step
   * @return the result of the step
   * @throws InventoryBatchEntryException carrying the step's refusal and the entry's position
   */
  private static <T> T onEntry(int index, @NotNull Supplier<T> step) {
    try {
      return step.get();
    } catch (AppException refusal) {
      throw new InventoryBatchEntryException(index + 1, refusal);
    }
  }

  /**
   * Prepares one Lager booking in the caller's transaction: takes the eligibility lock, checks that
   * the caller may book for the holder, and resolves and validates the entry.
   *
   * @param dto the entry
   * @param currentUserId the authenticated caller
   * @param items gives the held item an id names, or refuses it
   * @return the unsaved entry, ready to be written
   */
  private @NotNull PendingBookIn assembleBookIn(
      @NotNull InventoryItemCreateDto dto,
      UUID currentUserId,
      @NotNull Function<UUID, GameItem> items) {
    orderWrites.lockEligibility();
    UUID targetUserId = dto.userId() != null ? dto.userId() : currentUserId;
    stockCommands.requireBookIn(
        targetUserId,
        currentUserId,
        false,
        Boolean.TRUE.equals(dto.personal()),
        BookInRule.lager());
    GameItem gameItem = dto.gameItemId() != null ? items.apply(dto.gameItemId()) : null;
    return assemble(dto, gameItem, targetUserId, null);
  }

  /**
   * Creates an entry for {@code dto.userId()} with a note, exactly as {@link #createInventoryItem}
   * does but without its book-in check and its retired-item refusal, for a pool write whose caller
   * decided who may book and refused a retired item per op (REQ-XCH-045, REQ-P4K-013).
   *
   * @param dto the entry, naming its holder
   * @param note the note, or {@code null} for none
   * @return the entry that holds the stock afterwards, merged or new
   */
  @Transactional(propagation = Propagation.MANDATORY)
  InventoryItem createInPool(@NotNull InventoryItemCreateDto dto, @Nullable String note) {
    orderWrites.lockEligibility();
    GameItem gameItem =
        dto.gameItemId() != null
            ? Entities.require(gameItemRepository.findById(dto.gameItemId()), "GameItem not found")
            : null;
    return create(dto, gameItem, Objects.requireNonNull(dto.userId()), note);
  }

  /**
   * Validates, saves, audits and merges a new entry.
   *
   * @param dto the entry
   * @param gameItem the game item {@code dto.gameItemId()} names, resolved by the caller, or {@code
   *     null} for material stock
   * @param targetUserId the member who holds it
   * @param note the note, or {@code null} for none
   * @return the entry that holds the stock afterwards, merged or new
   */
  private @NotNull InventoryItem create(
      @NotNull InventoryItemCreateDto dto,
      @Nullable GameItem gameItem,
      @NotNull UUID targetUserId,
      @Nullable String note) {
    return write(assemble(dto, gameItem, targetUserId, note));
  }

  /**
   * Resolves and validates a new entry without locking or writing stock.
   *
   * @param dto the entry
   * @param gameItem the game item {@code dto.gameItemId()} names, resolved by the caller, or {@code
   *     null} for material stock
   * @param targetUserId the member who holds it
   * @param note the note, or {@code null} for none
   * @return the unsaved entry with its initial job-order allocations and merge policy
   * @throws NotFoundException when the holder or the location is unknown
   * @throws BadRequestException when the catalog-kind or quality rules are violated, or a game-item
   *     row names a mission
   */
  private @NotNull PendingBookIn assemble(
      @NotNull InventoryItemCreateDto dto,
      @Nullable GameItem gameItem,
      @NotNull UUID targetUserId,
      @Nullable String note) {
    final User user = Entities.require(userRepository.findById(targetUserId), "User not found");
    final Material material =
        dto.materialId() != null ? selectableMaterials.require(dto.materialId()) : null;
    final Location location =
        OfferedLocations.require(
            locationRepository.findById(dto.locationId()), "Location not found");

    if ((material == null) == (gameItem == null)) {
      throw new BadRequestException("Exactly one of materialId and gameItemId must be set");
    }
    if (material != null && dto.quality() == null) {
      throw new BadRequestException("Material stock requires a quality");
    }
    if (gameItem != null && dto.quality() != null) {
      throw new BadRequestException("Game-item stock carries no quality");
    }
    if (gameItem != null
        && (dto.missionId() != null
            || (dto.missionAllocations() != null && !dto.missionAllocations().isEmpty()))) {
      throw new BadRequestException("Game-item stock cannot be assigned to a mission");
    }

    boolean isStolen = Boolean.TRUE.equals(dto.stolen());
    if (isStolen && !inventoryProperties.stolenMarkingEnabled()) {
      throw new BusinessConflictException("error.inventory.stolen.disabled");
    }
    Boolean isPersonal = dto.personal() != null ? dto.personal() : false;

    final OrgUnit owningOrgUnit =
        orgUnitStampingService.resolveOrgUnitForPickerOutputNullable(user, dto.owningOrgUnitId());

    InventoryItem item = new InventoryItem();
    item.setUser(user);
    item.setOwningOrgUnit(owningOrgUnit);
    item.setMaterial(material);
    item.setGameItem(gameItem);
    item.setLocation(location);
    item.setQuality(dto.quality());
    item.setAmount(ScuAmounts.roundToScuScale(dto.amount().doubleValue()));
    item.setPersonal(isPersonal);
    item.setStolen(isStolen);
    item.setNote(StringNormalization.trimToNull(note));
    List<InventoryAllocationInput> jobAllocations =
        effectiveAllocations(dto.jobOrderAllocations(), dto.jobOrderId(), item.getAmount());
    return new PendingBookIn(
        dto,
        item,
        jobAllocations,
        item.countsWholeUnits() || Boolean.TRUE.equals(dto.mergeStock()));
  }

  /**
   * Locks the destination of an assembled entry, then saves, audits and merges it.
   *
   * @param pending the assembled entry
   * @return the entry that holds the stock afterwards, merged or new
   * @throws BadRequestException when a personal entry carries an allocation
   */
  private @NotNull InventoryItem write(@NotNull PendingBookIn pending) {
    InventoryItemCreateDto dto = pending.request();
    InventoryItem item = pending.item();
    List<InventoryAllocationInput> jobAllocations = pending.jobAllocations();
    provisionRecorder.prepareInitial(item, jobAllocations, pending.merge());
    List<InventoryAllocationInput> missionAllocations =
        effectiveAllocations(dto.missionAllocations(), dto.missionId(), item.getAmount());
    if (Boolean.TRUE.equals(item.getPersonal())
        && (!jobAllocations.isEmpty() || !missionAllocations.isEmpty())) {
      throw new BadRequestException("Personal items cannot be assigned to a mission or job order");
    }
    inventoryAllocationService.addInitialAllocations(item, jobAllocations, missionAllocations);

    orderWrites.assertRow(item);

    InventoryItem saved = inventoryItemRepository.save(item);
    auditRecorder.record(
        InventoryAuditEventType.INVENTORY_ITEM_CREATED,
        item.getId(),
        InventoryAuditLabels.label(item),
        item.getUser().getId(),
        AuditDetails.of("qty", item.getAmount())
            .with("q", item.getQuality())
            .with("personal", item.getPersonal())
            .with(
                "jobOrder",
                InventoryAuditLabels.jobOrderRef(
                    item, inventoryAllocationService::jobOrderDisplayIdOf))
            .with(
                "mission",
                InventoryAuditLabels.missionName(item, inventoryAllocationService::missionNameOf)));
    provisionRecorder.recordInitial(saved, jobAllocations);
    return inventoryCheckoutService.mergeStockIfRequested(
        saved, Boolean.TRUE.equals(dto.mergeStock()));
  }

  /**
   * Earmarks part of a non-personal entry to a job order or mission (REQ-INV-027); delegates to
   * {@link InventoryAllocationService#addAllocation}.
   *
   * @param id the inventory entry id
   * @param dto dimension, target, amount and echoed entry version
   * @param currentUserId the authenticated caller
   * @param isLogistician whether the caller is a logistician or above
   * @return the updated entry with its new version
   */
  @Transactional
  public InventoryItemDto addAllocation(
      UUID id, InventoryAllocationWriteDto dto, UUID currentUserId, boolean isLogistician) {
    return inventoryAllocationService.addAllocation(id, dto, currentUserId, isLogistician);
  }

  /**
   * Changes the amount of an existing allocation slice (REQ-INV-027); delegates to {@link
   * InventoryAllocationService#changeAllocation}.
   *
   * @param id the inventory entry id
   * @param dto dimension, target, new amount and echoed entry version
   * @param currentUserId the authenticated caller
   * @param isLogistician whether the caller is a logistician or above
   * @return the updated entry
   */
  @Transactional
  public InventoryItemDto changeAllocation(
      UUID id, InventoryAllocationWriteDto dto, UUID currentUserId, boolean isLogistician) {
    return inventoryAllocationService.changeAllocation(id, dto, currentUserId, isLogistician);
  }

  /**
   * Removes an allocation slice, returning its amount to the unallocated remainder (REQ-INV-027);
   * delegates to {@link InventoryAllocationService#removeAllocation}.
   *
   * @param id the inventory entry id
   * @param dto dimension, target and echoed entry version; amount is ignored
   * @param currentUserId the authenticated caller
   * @param isLogistician whether the caller is a logistician or above
   * @return the updated entry
   */
  @Transactional
  public InventoryItemDto removeAllocation(
      UUID id, InventoryAllocationWriteDto dto, UUID currentUserId, boolean isLogistician) {
    return inventoryAllocationService.removeAllocation(id, dto, currentUserId, isLogistician);
  }

  /**
   * Resolves the check-in allocations for one dimension (REQ-INV-027): the explicit list when
   * non-empty, else a single full-amount allocation for {@code singleId}, else none.
   *
   * @param explicit the per-target split list; may be {@code null} or empty
   * @param singleId the single job-order or mission id; may be {@code null}
   * @param fullAmount the entry's amount, used for the single-id fallback
   * @return the allocations to write; never {@code null}
   */
  private static List<InventoryAllocationInput> effectiveAllocations(
      @Nullable List<InventoryAllocationInput> explicit,
      @Nullable UUID singleId,
      double fullAmount) {
    if (explicit != null && !explicit.isEmpty()) {
      return explicit;
    }
    if (singleId != null) {
      return List.of(new InventoryAllocationInput(singleId, fullAmount, null));
    }
    return List.of();
  }

  /**
   * A new entry resolved and validated but not yet locked or written.
   *
   * @param request the entry as the caller sent it
   * @param item the unsaved entry
   * @param jobAllocations its initial job-order allocations
   * @param merge whether it merges into matching stock
   */
  private record PendingBookIn(
      @NotNull InventoryItemCreateDto request,
      @NotNull InventoryItem item,
      @NotNull List<InventoryAllocationInput> jobAllocations,
      boolean merge) {

    /**
     * Describes the destination the stock plan locks for this entry.
     *
     * @return the holder, lot, order targets, pool and merge policy of the entry
     */
    StockCommands.StockBookInScope scope() {
      return InventoryProvisionRecorder.bookInScope(item, jobAllocations, merge);
    }
  }

  /**
   * Sets, updates or removes an inventory item's note. The owner may always edit it; others only
   * when {@code isLogistician}. A blank note is stored as {@code null}; the supplied {@code
   * version} is checked.
   *
   * @throws NotFoundException when the item is unknown
   */
  @Transactional
  public InventoryItemDto updateNote(
      UUID id, InventoryItemNoteUpdateRequest request, UUID currentUserId, boolean isLogistician) {
    orderWrites.lockEligibility();
    InventoryItem item =
        Entities.require(inventoryItemRepository.findById(id), "Inventory item not found");

    boolean isOwner = item.getUser().getId().equals(currentUserId);
    if (!isOwner && !isLogistician) {
      throw new AccessDeniedException(
          "You are not allowed to modify the note of this inventory item");
    }

    OptimisticLock.checkOptionalClient(
        item.getVersion(), request.version(), InventoryItem.class, id);

    String normalizedNote = StringNormalization.trimToNull(request.note());
    item.setNote(normalizedNote);

    orderWrites.assertOrders(
        item.getJobOrderAllocations().stream()
            .map(InventoryJobOrderAllocation::getJobOrderId)
            .toList());

    InventoryItem saved = inventoryItemRepository.saveAndFlush(item);
    auditRecorder.record(
        InventoryAuditEventType.INVENTORY_ITEM_NOTE_UPDATED,
        item.getId(),
        InventoryAuditLabels.label(item),
        item.getUser().getId(),
        normalizedNote == null
            ? "note=cleared"
            : "note=present(" + normalizedNote.length() + " chars)");
    return inventoryItemMapper.toDto(saved);
  }

  /**
   * Books out an inventory item as DISCARD, TRANSFER or SELL; delegates to {@link
   * InventoryCheckoutService#bookOutInventoryItem}. A depleted row is deleted.
   *
   * @param id the source inventory row id
   * @param dto type, amount, version and transfer/sell fields
   * @param currentUserId the caller's user id
   * @param isAdmin whether the caller is an admin (bypasses the owner check)
   * @return the reduced source or new target row, or {@code null} when the row is depleted
   * @throws NotFoundException when the item is unknown
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BadRequestException when the amount
   *     exceeds stock, a SELL lacks terminal or amount, or a TRANSFER has no target (REQ-INV-025)
   */
  @Nullable
  @Transactional
  public InventoryItemDto bookOutInventoryItem(
      UUID id, InventoryItemBookOutDto dto, UUID currentUserId, boolean isAdmin) {
    orderWrites.lockEligibility();
    return inventoryCheckoutService.bookOutInventoryItem(id, dto, currentUserId, isAdmin);
  }

  /**
   * Moves part or all of a row between the owner's personal pool and the shared pool (REQ-INV-007);
   * delegates to {@link InventoryCheckoutService#rebookPersonal}.
   *
   * @param id the source inventory row id
   * @param dto amount, version and target org-unit pool
   * @param currentUserId the caller's user id
   * @param isAdmin whether the caller is an admin (bypasses the owner check)
   * @return the new row holding the moved quantity
   * @throws NotFoundException when the source row or the picked org unit is unknown
   * @throws BadRequestException when the amount is invalid or the personal invariant would break
   */
  @Transactional
  public InventoryItemDto rebookPersonal(
      UUID id, InventoryItemPersonalRebookDto dto, UUID currentUserId, boolean isAdmin) {
    orderWrites.lockEligibility();
    return inventoryCheckoutService.rebookPersonal(id, dto, currentUserId, isAdmin);
  }

  /**
   * Deletes every non-personal inventory item ("Einheitslager leeren"); delegates to {@link
   * InventoryCheckoutService#deleteAllGlobalInventory}.
   *
   * @return number of rows deleted
   */
  @Transactional
  public int deleteAllGlobalInventory() {
    orderWrites.lockEligibility();
    return inventoryCheckoutService.deleteAllGlobalInventory();
  }

  /**
   * Bulk-checkout: removes all inventory items with the given IDs that belong to the authenticated
   * user. Delegates to {@link InventoryCheckoutService#bulkCheckout}.
   *
   * @param request the bulk checkout request containing item IDs
   * @param currentUserId the UUID of the authenticated user (JWT sub)
   */
  @Transactional
  public void bulkCheckout(BulkCheckoutRequest request, UUID currentUserId) {
    orderWrites.lockEligibility();
    inventoryCheckoutService.bulkCheckout(request, currentUserId);
  }

  /**
   * Rebooks the listed rows of the caller's own inventory in one action (REQ-INV-036); rows already
   * at the target are skipped, any other obstacle aborts. Delegates to {@link
   * InventoryCheckoutService#bulkRebook}.
   *
   * @param request the selection, mode and target fields
   * @param currentUserId the caller's user id
   * @return the moved and skipped counts
   */
  @Transactional
  public BulkRebookResultDto bulkRebook(BulkRebookRequest request, UUID currentUserId) {
    orderWrites.lockEligibility();
    return inventoryCheckoutService.bulkRebook(request, currentUserId);
  }

  /**
   * Updates an inventory item's delivered flag; delegates to {@link
   * InventoryCheckoutService#updateDelivered}.
   *
   * @param id the inventory item id
   * @param request delivered flag and version
   * @param currentUserId the caller's user id
   * @param isLogistician whether the caller has logistician rights or higher
   * @return the updated {@link InventoryItemDto}
   * @throws NotFoundException when the item is unknown
   */
  @Transactional
  public InventoryItemDto updateDelivered(
      UUID id, UpdateDeliveredRequest request, UUID currentUserId, boolean isLogistician) {
    orderWrites.lockEligibility();
    return inventoryCheckoutService.updateDelivered(id, request, currentUserId, isLogistician);
  }
}
