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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.inventory.api.ExchangeOrgStockEntryRow;
import de.greluc.krt.profit.basetool.backend.inventory.api.ExchangeOrgStockLotRow;
import de.greluc.krt.profit.basetool.backend.inventory.api.ExchangeStockLotRow;
import de.greluc.krt.profit.basetool.backend.inventory.api.ExchangeStockSplitRow;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryGameItemReferenceDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryItemDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.JobOrderAllocationDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.JobOrderGameItemStockRow;
import de.greluc.krt.profit.basetool.backend.inventory.api.JobOrderMaterialStockRow;
import de.greluc.krt.profit.basetool.backend.inventory.api.LinkedStockRow;
import de.greluc.krt.profit.basetool.backend.inventory.api.MaterialHandoverFact;
import de.greluc.krt.profit.basetool.backend.inventory.api.MissionAllocationDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.OrderLinkedStockRows;
import de.greluc.krt.profit.basetool.backend.inventory.api.OrderMaterialScope;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityFragment;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityProvenance;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockReads;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockRow;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockViewerAccess;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Lager's published reads over its repository, for the exchange, the job order and the
 * Materialbörse, and the material earmarks the layer's stock projection reads.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InventoryStockReads
    implements StockReads, OrderLinkedStockRows, StockQuantityProvenance {

  private final InventoryItemRepository inventoryRepository;
  private final InventoryItemMapper inventoryItemMapper;
  private final InventoryStockSplitRepository splitRepository;
  private final InventoryDonationSourceRepository donationSourceRepository;
  private final StockViewerAccess stockViewerAccess;
  private final InventoryStockPlanningReads planningReads;

  @Override
  public @NotNull List<UUID> earmarkedRowIds(@NotNull UUID orderId) {
    return List.copyOf(
        inventoryRepository.findAllocationReleaseRowIds(orderId, true, List.of(), List.of()));
  }

  @Override
  public @NotNull List<UUID> earmarkedMaterialRowIds(
      @NotNull UUID orderId, @NotNull Collection<UUID> materialIds) {
    return materialIds.isEmpty()
        ? List.of()
        : List.copyOf(
            inventoryRepository.findAllocationReleaseRowIds(
                orderId, false, materialIds, List.of()));
  }

  @Override
  public @NotNull List<UUID> earmarkedGameItemRowIds(
      @NotNull UUID orderId, @NotNull Collection<UUID> gameItemIds) {
    return gameItemIds.isEmpty()
        ? List.of()
        : List.copyOf(
            inventoryRepository.findAllocationReleaseRowIds(
                orderId, false, List.of(), gameItemIds));
  }

  @Override
  public @NotNull List<UUID> earmarkedItemConsumptionRowIds(
      @NotNull UUID orderId, @NotNull Map<UUID, Double> requestedAmounts) {
    if (requestedAmounts.isEmpty()) {
      return List.of();
    }
    return InventoryItemConsumptionPrefix.select(
            inventoryRepository.findItemConsumptionFacts(orderId, requestedAmounts.keySet()),
            requestedAmounts)
        .rowIds();
  }

  @Override
  public @NotNull List<MaterialHandoverFact> materialHandoverFacts(
      @NotNull UUID orderId, @NotNull Collection<UUID> rowIds) {
    return rowIds.isEmpty()
        ? List.of()
        : List.copyOf(inventoryRepository.findMaterialHandoverFacts(orderId, rowIds));
  }

  @Override
  public @NotNull List<UUID> donationEarmarkedRowIds(@NotNull UUID donationId) {
    return List.copyOf(inventoryRepository.findDonationAllocationRowIds(donationId));
  }

  @Override
  public @NotNull List<UUID> donationsEarmarkedOn(@NotNull Collection<UUID> rowIds) {
    return rowIds.isEmpty()
        ? List.of()
        : List.copyOf(inventoryRepository.findDonationIdsOnRowArray(UuidArrayLiteral.of(rowIds)));
  }

  @Override
  public @NotNull Map<String, List<StockRow>> lotRows(
      @NotNull UUID holder,
      @NotNull Collection<de.greluc.krt.profit.basetool.backend.inventory.api.StockLot> lots) {
    return planningReads.read(holder, lots).views();
  }

  @Override
  public @NotNull List<StockQuantityFragment> quantityOf(@NotNull UUID rowId) {
    return Entities.require(inventoryRepository.findById(rowId), "Inventory item not found")
        .getQuantityProvenance();
  }

  @Override
  public @NotNull List<ExchangeStockLotRow> exchangeLots(
      @NotNull UUID member, @NotNull UUID after, int limit) {
    return inventoryRepository.findExchangeLots(member, after, limit);
  }

  @Override
  public @NotNull List<ExchangeOrgStockLotRow> exchangeOrgLots(
      @NotNull Collection<UUID> units, @NotNull UUID after, int limit) {
    return units.isEmpty()
        ? List.of()
        : inventoryRepository.findExchangeOrgLots(units, after, limit);
  }

  @Override
  public @NotNull List<ExchangeOrgStockLotRow> exchangeOrgLotsByKeys(
      @NotNull Collection<UUID> units, @NotNull Collection<String> keys) {
    return units.isEmpty() || keys.isEmpty()
        ? List.of()
        : inventoryRepository.findExchangeOrgLotsByKeys(units, keys);
  }

  @Override
  public @NotNull List<ExchangeOrgStockEntryRow> exchangeOrgEntries(
      @NotNull Collection<UUID> units, @NotNull Collection<String> keys) {
    if (units.isEmpty() || keys.isEmpty()) {
      return new ArrayList<>();
    }
    List<InventoryItemRepository.ExchangeOrgEntryKey> entryKeys =
        inventoryRepository.findExchangeOrgEntryKeys(units, keys);
    if (entryKeys.isEmpty()) {
      return new ArrayList<>();
    }
    Map<UUID, InventoryItem> rows =
        inventoryRepository
            .findAllWithUserByIdIn(
                entryKeys.stream().map(InventoryItemRepository.ExchangeOrgEntryKey::getId).toList())
            .stream()
            .collect(Collectors.toMap(InventoryItem::getId, Function.identity()));
    List<ExchangeOrgStockEntryRow> entries = new ArrayList<>(entryKeys.size());
    for (InventoryItemRepository.ExchangeOrgEntryKey key : entryKeys) {
      InventoryItem row = rows.get(key.getId());
      if (row != null) {
        entries.add(entryOf(key.getLotKey(), row));
      }
    }
    return entries;
  }

  /**
   * Builds the entry of one shared row with its holder's shown name and its earmarks.
   *
   * @param lotKey the org-stock lot key of the row's lot
   * @param row the row, its holder loaded
   * @return the entry
   */
  private @NotNull ExchangeOrgStockEntryRow entryOf(
      @NotNull String lotKey, @NotNull InventoryItem row) {
    User holder = row.getUser();
    List<ExchangeOrgStockEntryRow.JobOrder> jobOrders =
        row.getJobOrderAllocations().stream()
            .map(slice -> {
              JobOrderAllocationDto dto = inventoryItemMapper.jobOrderAllocationToDto(slice);
              return new ExchangeOrgStockEntryRow.JobOrder(
                  slice.getJobOrderId(),
                  dto == null ? null : dto.jobOrderDisplayId(),
                  amountOf(slice.getAmount()),
                  Boolean.TRUE.equals(slice.getDelivered()));
            })
            .toList();
    List<ExchangeOrgStockEntryRow.Mission> missions =
        row.getMissionAllocations().stream()
            .map(slice -> {
              MissionAllocationDto dto = inventoryItemMapper.missionAllocationToDto(slice);
              return new ExchangeOrgStockEntryRow.Mission(
                  slice.getMissionId(),
                  dto == null ? null : dto.missionName(),
                  amountOf(slice.getAmount()));
            })
            .toList();
    Long version = row.getVersion();
    return new ExchangeOrgStockEntryRow(
        lotKey,
        row.getId(),
        version == null ? 0L : version,
        holder.getId(),
        holder.getEffectiveName(),
        amountOf(row.getAmount()),
        row.getNote(),
        jobOrders,
        missions);
  }

  /**
   * Reads a stored amount, an absent one as zero.
   *
   * @param amount the stored amount, or {@code null}
   * @return the amount
   */
  private static double amountOf(@Nullable Double amount) {
    return amount == null ? 0 : amount;
  }

  @Override
  public @NotNull List<ExchangeStockLotRow> exchangeLotsByKeys(
      @NotNull UUID member, @NotNull Collection<String> keys) {
    return inventoryRepository.findExchangeLotsByKeys(member, keys);
  }

  @Override
  public @NotNull List<ExchangeStockSplitRow> exchangeLotSplits(
      @NotNull UUID member, @NotNull Collection<String> keys) {
    return keys.isEmpty() ? List.of() : splitRepository.findExchangeLotSplits(member, keys);
  }

  @Override
  public long countExchangeLots(@NotNull UUID member) {
    return inventoryRepository.countExchangeLots(member);
  }

  @Override
  public long countPoolEntries(@NotNull UUID poolUnitId) {
    return inventoryRepository.countPoolEntries(poolUnitId);
  }

  @Override
  public @NotNull List<JobOrderGameItemStockRow> gameItemStockOfOrders(
      @NotNull Collection<UUID> jobOrderIds) {
    return inventoryRepository.findGameItemStockRowsByJobOrderIds(jobOrderIds);
  }

  @Override
  public @NotNull List<JobOrderMaterialStockRow> materialStockOfOrders(
      @NotNull Collection<UUID> jobOrderIds) {
    return inventoryRepository.findMaterialStockRowsByJobOrderIds(jobOrderIds);
  }

  @Override
  public @NotNull List<OrderMaterialScope> materialScopesSharingRowsWithOrders(
      @NotNull Collection<UUID> jobOrderIds) {
    return jobOrderIds.isEmpty()
        ? List.of()
        : inventoryRepository.findMaterialScopesSharingRowsWithOrders(jobOrderIds);
  }

  @Override
  public @NotNull List<LinkedStockRow> materialRowsOfOrder(@NotNull UUID jobOrderId) {
    return inventoryRepository.findByJobOrderIdOrdered(jobOrderId).stream()
        .map(item -> linkedRow(item, jobOrderId, null))
        .toList();
  }

  @Override
  public @NotNull List<LinkedStockRow> gameItemRowsOfOrder(@NotNull UUID jobOrderId) {
    return inventoryRepository.findGameItemRowsByJobOrderIdOrdered(jobOrderId).stream()
        .map(item ->
            linkedRow(
                item, jobOrderId, inventoryItemMapper.gameItemToReferenceDto(item.getGameItem())))
        .toList();
  }

  @Override
  public @NotNull List<InventoryItemDto> rowsOfOrderForMaterial(
      @NotNull UUID jobOrderId, @NotNull UUID materialId) {
    return inventoryRepository.findByJobOrderIdAndMaterialId(jobOrderId, materialId).stream()
        .map(inventoryItemMapper::toDto)
        .toList();
  }

  @Override
  public @NotNull List<InventoryItemDto> orphanedRowsOfOrder(
      @NotNull UUID jobOrderId,
      @NotNull Set<UUID> requiredMaterialIds,
      @NotNull Set<UUID> requiredGameItemIds) {
    return Stream.concat(
            inventoryRepository.findByJobOrderIdOrdered(jobOrderId).stream()
                .filter(item ->
                    item.getMaterial() == null
                        || !requiredMaterialIds.contains(item.getMaterial().getId())),
            inventoryRepository.findGameItemRowsByJobOrderIdOrdered(jobOrderId).stream()
                .filter(item ->
                    item.getGameItem() == null
                        || !requiredGameItemIds.contains(item.getGameItem().getId())))
        .map(inventoryItemMapper::toDto)
        .toList();
  }

  @Override
  public @NotNull Optional<StockRow> findRow(@NotNull UUID rowId) {
    return inventoryRepository.findById(rowId).map(StockRow.class::cast);
  }

  @Override
  public @NotNull List<StockRow> findRowsWithMaterial(@NotNull Collection<UUID> rowIds) {
    return new ArrayList<StockRow>(inventoryRepository.findWithMaterialByIdIn(rowIds));
  }

  @Override
  public @NotNull List<StockRow> releasableRows(
      @NotNull UUID userId,
      @Nullable String query,
      boolean includeMaterial,
      boolean includeItem,
      int limit) {
    return new ArrayList<StockRow>(
        inventoryRepository.findReleasableForUser(
            userId, query, includeMaterial, includeItem, PageRequest.of(0, limit)));
  }

  @Override
  public @NotNull List<StockRow> donatableRows(
      @NotNull UUID userId, @Nullable UUID materialId, @Nullable UUID gameItemId) {
    return new ArrayList<StockRow>(
        donationSourceRepository.findDonatableForUser(userId, materialId, gameItemId));
  }

  /**
   * Projects one Lager row earmarked to an order into its stock-view row.
   *
   * @param item the row with owner, location and catalogue entry loaded
   * @param jobOrderId the order whose slice is read
   * @param gameItem the row's game-item reference, or {@code null} for a material row
   * @return the stock-view row
   */
  private @NotNull LinkedStockRow linkedRow(
      @NotNull InventoryItem item,
      @NotNull UUID jobOrderId,
      @Nullable InventoryGameItemReferenceDto gameItem) {
    User owner = item.getUser();
    InventoryJobOrderAllocation slice = InventoryAllocations.jobOrderSlice(item, jobOrderId);
    Double sliceAmount = slice == null ? null : slice.getAmount();
    Material material = gameItem == null ? Objects.requireNonNull(item.getMaterial()) : null;
    return new LinkedStockRow(
        item.getId(),
        item.getVersion() != null ? item.getVersion() : 0L,
        owner.getDisplayName() != null ? owner.getDisplayName() : owner.getUsername(),
        owner.getId(),
        item.getLocation().getName(),
        item.getLocation().getId(),
        material != null ? material.getName() : null,
        material != null ? material.getNameDe() : null,
        item.getQuality(),
        gameItem,
        item.getAmount(),
        sliceAmount != null ? sliceAmount : item.getAmount(),
        slice != null && Boolean.TRUE.equals(slice.getDelivered()),
        stockViewerAccess.mayEditInventoryItem(item.getId(), owner.getId()));
  }
}
