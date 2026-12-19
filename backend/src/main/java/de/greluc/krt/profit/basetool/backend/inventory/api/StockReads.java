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

package de.greluc.krt.profit.basetool.backend.inventory.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The reads another module may ask of the Lager: the exchange's lots, the stock earmarked to a job
 * order and the rows the Materialbörse offers. One method per real use; none exposes a repository.
 * Every read joins the caller's transaction or runs in a read-only one of its own.
 */
public interface StockReads {

  /**
   * Reads every existing physical row carrying an allocation to one order.
   *
   * @param orderId the allocation target
   * @return immutable physical row identities without viewer metadata or a write grant
   */
  @NotNull
  List<UUID> earmarkedRowIds(@NotNull UUID orderId);

  /**
   * Reads physical rows allocated to one order on the selected materials.
   *
   * @param orderId the allocation target
   * @param materialIds the materials; an empty selection returns no rows
   * @return immutable physical row identities
   */
  @NotNull
  List<UUID> earmarkedMaterialRowIds(@NotNull UUID orderId, @NotNull Collection<UUID> materialIds);

  /**
   * Reads physical rows allocated to one order on the selected game items.
   *
   * @param orderId the allocation target
   * @param gameItemIds the game items; an empty selection returns no rows
   * @return immutable physical row identities
   */
  @NotNull
  List<UUID> earmarkedGameItemRowIds(@NotNull UUID orderId, @NotNull Collection<UUID> gameItemIds);

  /**
   * Selects exact oldest-first stock prefixes of a complete earmarked game-item consumption.
   *
   * @param orderId the allocation target
   * @param requestedAmounts total requested quantity per game item
   * @return immutable selected physical row identities, granting no mutation authority
   */
  @NotNull
  List<UUID> earmarkedItemConsumptionRowIds(
      @NotNull UUID orderId, @NotNull Map<UUID, Double> requestedAmounts);

  /**
   * Reads named material-handover facts without managed rows, viewer metadata or stock locks.
   *
   * @param orderId the allocation target
   * @param rowIds the named physical rows; an empty selection returns no facts
   * @return immutable current facts, retaining wrong-kind rows and omitting unknown identities
   */
  @NotNull
  List<MaterialHandoverFact> materialHandoverFacts(
      @NotNull UUID orderId, @NotNull Collection<UUID> rowIds);

  /**
   * Reads the current physical rows carrying a pending donation's allocation.
   *
   * @param donationId the allocation target
   * @return immutable current row identities in deterministic order without a write grant
   */
  @NotNull
  List<UUID> donationEarmarkedRowIds(@NotNull UUID donationId);

  /**
   * Reads the donations whose earmarks lie on the given rows now, wherever each was pledged from: a
   * merge carries a donation's slice to the row it keeps.
   *
   * @param rowIds the rows; an empty selection returns no donations
   * @return immutable distinct donation ids in ascending order
   */
  @NotNull
  List<UUID> donationsEarmarkedOn(@NotNull Collection<UUID> rowIds);

  /**
   * Reads immutable physical snapshots of all declared holder lots without stock locks.
   *
   * @param holder the holder of every lot
   * @param lots every lot the calling sequential policy reads
   * @return immutable rows in ordinary book-out order, including empty declared lots
   */
  @NotNull
  Map<String, List<StockRow>> lotRows(@NotNull UUID holder, @NotNull Collection<StockLot> lots);

  /**
   * Returns one snapshot page of a member's lots, ordered by their lowest row id (REQ-XCH-016).
   *
   * @param member the member
   * @param after the lowest row id of the last lot delivered, or the zero id for the first page
   * @param limit the most lots to return
   * @return the lots
   */
  @NotNull
  List<ExchangeStockLotRow> exchangeLots(@NotNull UUID member, @NotNull UUID after, int limit);

  /**
   * Returns one snapshot page of the shared lots of the given units' pools, ordered by their lowest
   * row id (REQ-XCH-042).
   *
   * @param units the units whose pools are read; an empty collection yields an empty list
   * @param after the lowest row id of the last lot delivered, or the zero id for the first page
   * @param limit the most lots to return
   * @return the lots
   */
  @NotNull
  List<ExchangeOrgStockLotRow> exchangeOrgLots(
      @NotNull Collection<UUID> units, @NotNull UUID after, int limit);

  /**
   * Returns the shared lots of the given units' pools with the given keys, as they are now
   * (REQ-XCH-042).
   *
   * @param units the units whose pools are read; an empty collection yields an empty list
   * @param keys the org-stock lot keys; an empty collection yields an empty list
   * @return the lots that still hold rows
   */
  @NotNull
  List<ExchangeOrgStockLotRow> exchangeOrgLotsByKeys(
      @NotNull Collection<UUID> units, @NotNull Collection<String> keys);

  /**
   * Returns the shared rows of the given lots of the given units' pools with their holders and
   * earmarks, ordered by lot key and row id (REQ-XCH-043).
   *
   * @param units the units whose pools are read; an empty collection yields an empty list
   * @param keys the org-stock lot keys; an empty collection yields an empty list
   * @return one row per shared Lager row of those lots
   */
  @NotNull
  List<ExchangeOrgStockEntryRow> exchangeOrgEntries(
      @NotNull Collection<UUID> units, @NotNull Collection<String> keys);

  /**
   * Returns the member's lots with the given keys, as they are now.
   *
   * @param member the member
   * @param keys the lot keys
   * @return the lots that still hold rows
   */
  @NotNull
  List<ExchangeStockLotRow> exchangeLotsByKeys(
      @NotNull UUID member, @NotNull Collection<String> keys);

  /**
   * Returns how the member's lots with the given keys split into personal stock and the member's
   * own shared stock per org-unit pool (REQ-XCH-016).
   *
   * @param member the member
   * @param keys the lot keys; an empty collection yields an empty list
   * @return one part per lot and pool, the personal part with no unit; shared rows without a unit
   *     count as personal
   */
  @NotNull
  List<ExchangeStockSplitRow> exchangeLotSplits(
      @NotNull UUID member, @NotNull Collection<String> keys);

  /**
   * Counts a member's lots, personal and shared, as the exchange keys them.
   *
   * @param member the member
   * @return the number of lots
   */
  long countExchangeLots(@NotNull UUID member);

  /**
   * Counts the shared entries of one org unit's pool, for the org stock's mass-change guard
   * (REQ-XCH-046).
   *
   * @param poolUnitId the org unit whose pool is counted
   * @return the number of shared entries
   */
  long countPoolEntries(@NotNull UUID poolUnitId);

  /**
   * Returns every game-item earmark of the given job orders as one row each, in a single query
   * (REQ-INV-039).
   *
   * @param jobOrderIds the orders; an empty collection yields an empty list
   * @return one row per game-item slice
   */
  @NotNull
  List<JobOrderGameItemStockRow> gameItemStockOfOrders(@NotNull Collection<UUID> jobOrderIds);

  /**
   * Returns the material rows earmarked to a job order, sorted by owner, location, material name,
   * quality descending and amount descending (REQ-ORDERS-028).
   *
   * @param jobOrderId the order
   * @return the order's material rows
   */
  @NotNull
  List<LinkedStockRow> materialRowsOfOrder(@NotNull UUID jobOrderId);

  /**
   * Returns the game-item rows earmarked to a job order, sorted by owner, location, game-item name
   * and amount descending (REQ-ORDERS-028).
   *
   * @param jobOrderId the order
   * @return the order's game-item rows
   */
  @NotNull
  List<LinkedStockRow> gameItemRowsOfOrder(@NotNull UUID jobOrderId);

  /**
   * Returns the rows of one material earmarked to a job order as Lager DTOs, in the finder's order.
   *
   * @param jobOrderId the order
   * @param materialId the material
   * @return the linked rows
   */
  @NotNull
  List<InventoryItemDto> rowsOfOrderForMaterial(@NotNull UUID jobOrderId, @NotNull UUID materialId);

  /**
   * Returns the rows earmarked to a job order whose material or game item the order does not
   * require (REQ-ORDERS-019), material rows first.
   *
   * @param jobOrderId the order
   * @param requiredMaterialIds the materials the order requires
   * @param requiredGameItemIds the game items the order requires
   * @return the orphaned rows as Lager DTOs
   */
  @NotNull
  List<InventoryItemDto> orphanedRowsOfOrder(
      @NotNull UUID jobOrderId,
      @NotNull Set<UUID> requiredMaterialIds,
      @NotNull Set<UUID> requiredGameItemIds);

  /**
   * Loads one Lager row.
   *
   * @param rowId the row
   * @return the row, or empty when unknown
   */
  @NotNull
  Optional<StockRow> findRow(@NotNull UUID rowId);

  /**
   * Loads the given Lager rows with their material in one read.
   *
   * @param rowIds the rows
   * @return the existing rows
   */
  @NotNull
  List<StockRow> findRowsWithMaterial(@NotNull Collection<UUID> rowIds);

  /**
   * Returns the member's own material and game-item rows for the Materialbörse release picker,
   * ordered by catalogue name and capped before the page is cut (REQ-MARKET-014).
   *
   * @param userId the member
   * @param query a pre-lowercased {@code %fragment%} matched against the material or game-item
   *     name, or {@code null} for no filter
   * @param includeMaterial whether material rows are included
   * @param includeItem whether game-item rows are included
   * @param limit the cap on the number of rows
   * @return the matching rows
   */
  @NotNull
  List<StockRow> releasableRows(
      @NotNull UUID userId,
      @Nullable String query,
      boolean includeMaterial,
      boolean includeItem,
      int limit);

  /**
   * Returns the member's own rows of one material or game item that are not marked stolen, with
   * their donation slices loaded, for the stock picker of a pledge (REQ-SUP-025).
   *
   * @param userId the member
   * @param materialId the material, or {@code null} for a game item
   * @param gameItemId the game item, or {@code null} for a material
   * @return the rows, best quality first
   */
  @NotNull
  List<StockRow> donatableRows(
      @NotNull UUID userId, @Nullable UUID materialId, @Nullable UUID gameItemId);
}
