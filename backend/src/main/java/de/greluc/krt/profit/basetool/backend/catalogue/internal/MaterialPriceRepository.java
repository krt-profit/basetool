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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PairKeyRef;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for Material Price. */
@Repository
public interface MaterialPriceRepository extends JpaRepository<MaterialPrice, UUID> {
  /** Derived Spring-Data query - returns entities matching {@code MaterialIdAndTerminalId}. */
  Optional<MaterialPrice> findByMaterialIdAndTerminalId(UUID materialId, UUID terminalId);

  /**
   * Locks a chunk before comparing its observations, including rows whose prices remain unchanged.
   *
   * @param ids existing price rows of this chunk
   * @return the rows in database lock order
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT p FROM MaterialPrice p WHERE p.id IN :ids ORDER BY p.id")
  List<MaterialPrice> lockForObservation(@Param("ids") Collection<UUID> ids);

  /**
   * Clears the price, SCU and inventory-grade columns of the given stale {@link MaterialPrice} rows
   * at the end of a UEX commodity-price sync, keeping the rows themselves.
   *
   * <p>Already-cleared rows are skipped. Pending upserts are flushed first.
   *
   * @param ids the stale row ids to clear, in caller-bounded chunks computed from {@link
   *     #findIdsWithLivePrices()}
   * @return number of rows whose prices were cleared
   */
  @Modifying(flushAutomatically = true)
  @Query(
      """
      UPDATE MaterialPrice p
      SET p.priceBuy = NULL,
          p.priceSell = NULL,
          p.scuBuy = NULL,
          p.scuSell = NULL,
          p.scuSellStock = NULL,
          p.inventoryGradeBuy = NULL,
          p.inventoryGradeSell = NULL
      WHERE p.id IN :ids
      AND (p.priceBuy IS NOT NULL
           OR p.priceSell IS NOT NULL
           OR p.scuBuy IS NOT NULL
           OR p.scuSell IS NOT NULL
           OR p.scuSellStock IS NOT NULL
           OR p.inventoryGradeBuy IS NOT NULL
           OR p.inventoryGradeSell IS NOT NULL)
      """)
  int clearPricesByIds(@Param("ids") Collection<UUID> ids);

  /**
   * Returns the id of every {@link MaterialPrice} row that still carries a price, SCU or
   * inventory-grade value — the candidates for the stale-row sweep.
   *
   * @return ids of every row that currently holds a price / SCU / inventory-grade value
   */
  @Query(
      """
      SELECT p.id FROM MaterialPrice p
      WHERE p.priceBuy IS NOT NULL
         OR p.priceSell IS NOT NULL
         OR p.scuBuy IS NOT NULL
         OR p.scuSell IS NOT NULL
         OR p.scuSellStock IS NOT NULL
         OR p.inventoryGradeBuy IS NOT NULL
         OR p.inventoryGradeSell IS NOT NULL
      """)
  List<UUID> findIdsWithLivePrices();

  /**
   * Returns paged buy/sell prices for one material across every non-hidden terminal that buys or
   * sells it, projected into {@link MaterialPriceDto}.
   */
  @Query(
      """
          SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialPriceDto(
              p.id, t.name, p.priceBuy, p.priceSell, p.scuBuy, p.scuSell,
              p.inventoryGradeBuy, p.inventoryGradeSell,
              p.priceBuyAvg, p.priceSellAvg, p.scuBuyAvg, p.scuSellAvg, p.scuSellStockAvg,
              p.containerSizes, p.dateModified
          )
          FROM MaterialPrice p
          JOIN p.terminal t
          WHERE p.material.id = :materialId
          AND (t.hidden = false OR t.hidden IS NULL)
          AND (p.inventoryGradeBuy > 0 OR p.inventoryGradeSell > 0
               OR p.priceBuy > 0 OR p.priceSell > 0)
      """)
  Page<MaterialPriceDto> findPricesByMaterialId(
      @Param("materialId") UUID materialId, Pageable pageable);

  /**
   * Returns every non-hidden terminal that currently buys the given material, ordered by sell price
   * descending (best price first; {@code NULLS LAST} so terminals with unknown price land at the
   * bottom). A terminal qualifies when its sell side is traded, which is an inventory grade above 0
   * (REQ-TRADE-003), or its {@code priceSell} is positive.
   */
  @Query(
      """
          SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialSellingTerminalDto(
              t.id, t.name, p.priceSell
          )
          FROM MaterialPrice p
          JOIN p.terminal t
          WHERE p.material.id = :materialId
          AND (p.inventoryGradeSell > 0 OR p.priceSell > 0)
          AND (t.hidden = false OR t.hidden IS NULL)
          ORDER BY p.priceSell DESC NULLS LAST, t.name ASC
      """)
  List<MaterialSellingTerminalDto> findSellingTerminalsByMaterialId(
      @Param("materialId") UUID materialId);

  /**
   * Returns every non-hidden terminal that buys one of the given materials at a positive price, in
   * no particular order: the terminal set of the material overview and the material page.
   *
   * @param materialIds the materials to price; never empty, since an empty {@code IN} list is not
   *     portable
   * @return one row per (material, buying terminal)
   */
  @Query(
      """
          SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialSaleRow(
              p.material.id, t.name, p.priceSell, p.priceSellAvg
          )
          FROM MaterialPrice p
          JOIN p.terminal t
          WHERE p.material.id IN :materialIds
          AND p.priceSell > 0
          AND (t.hidden = false OR t.hidden IS NULL)
      """)
  List<MaterialSaleRow> findSaleRows(@Param("materialIds") Collection<UUID> materialIds);

  /**
   * Returns the prices of every material a non-hidden terminal buys or sells at a positive price,
   * for the price overview.
   *
   * @param name a part of the material name, matched case-insensitively and escaped for {@code
   *     LIKE}, or {@code null} for all
   * @return one row per (material, trading terminal)
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialTradeRow(
          m.id, m.name, m.nameDe, c.id, c.name, c.version,
          m.isIllegal, m.isVolatileQt, m.isVolatileTime,
          p.priceBuy, p.priceBuyAvg, p.priceSell, p.priceSellAvg
      )
      FROM MaterialPrice p
      JOIN p.material m
      LEFT JOIN m.category c
      JOIN p.terminal t
      WHERE (cast(:name as string) IS NULL
          OR LOWER(m.name) LIKE LOWER(CONCAT('%', cast(:name as string), '%')) ESCAPE '\\')
      AND (t.hidden = false OR t.hidden IS NULL)
      AND (p.priceBuy > 0 OR p.priceSell > 0)
      """)
  List<MaterialTradeRow> findTradeRows(@Param("name") @Nullable String name);

  /**
   * Returns flattened material/terminal/price rows for the trade-matrix view, excluding hidden
   * terminals and terminals with neither a buy nor a sell price.
   *
   * <p>{@code planetName} is the effective planet anchor: the terminal's planet, else its moon's
   * planet, else the planet named like its orbit; {@code null} for system-level terminals.
   *
   * <p>Each filter is optional ({@code null} = unfiltered; ADR-0105). Pass {@code null}, never an
   * empty collection, for an unconstrained {@code IN} filter.
   *
   * @param materialNames exact material names to keep, or {@code null} for all
   * @param starSystems exact star-system names to keep, or {@code null} for all
   * @param hasLoadingDock {@code TRUE} to keep only loading-dock terminals, {@code null} for all
   * @param isAutoLoad {@code TRUE} to keep only auto-load terminals, {@code null} for all
   * @param categoryIds the commodity categories to keep, or {@code null} for all
   * @param pageable the page request
   * @return the matching (material, terminal, price) matrix rows
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialMatrixItemDto(
          m.id, m.name, CASE WHEN m.isIllegal = 1 THEN true ELSE false END,
          CASE WHEN m.isVolatileQt = 1 THEN true ELSE false END,
          CASE WHEN m.isVolatileTime = 1 THEN true ELSE false END,
          c.id, c.name, c.version, t.id, t.name, t.nickname, t.starSystemName,
          p.priceBuy, p.priceSell,
          t.cityName, t.spaceStationName, t.outpostName,
          COALESCE(t.planetName, mn.planetName, pl.name),
          t.isJumpPoint, t.hasLoadingDock,
          t.isAutoLoad, m.nameDe, p.priceBuyAvg, p.priceSellAvg
      )
      FROM MaterialPrice p
      JOIN p.material m
      LEFT JOIN m.category c
      JOIN p.terminal t
      LEFT JOIN Moon mn ON mn.name = t.moonName AND mn.starSystemName = t.starSystemName
      LEFT JOIN Planet pl ON pl.name = t.orbitName AND pl.starSystemName = t.starSystemName
      WHERE (t.hidden = false OR t.hidden IS NULL)
      AND (p.inventoryGradeBuy > 0 OR p.inventoryGradeSell > 0
           OR p.priceBuy > 0 OR p.priceSell > 0)
      AND (:materialNames IS NULL OR m.name IN :materialNames)
      AND (:starSystems IS NULL OR t.starSystemName IN :starSystems)
      AND (:hasLoadingDock IS NULL OR t.hasLoadingDock = :hasLoadingDock)
      AND (:isAutoLoad IS NULL OR t.isAutoLoad = :isAutoLoad)
      AND (:categoryIds IS NULL OR c.id IN :categoryIds)
      """)
  Page<MaterialMatrixItemDto> findMatrixItems(
      @Param("materialNames") @Nullable Collection<String> materialNames,
      @Param("starSystems") @Nullable Collection<String> starSystems,
      @Param("hasLoadingDock") @Nullable Boolean hasLoadingDock,
      @Param("isAutoLoad") @Nullable Boolean isAutoLoad,
      @Param("categoryIds") @Nullable Collection<UUID> categoryIds,
      Pageable pageable);

  /**
   * Returns the categories with a commodity that {@link #findMatrixItems} lists, subgroups counted
   * only for themselves.
   *
   * @return the category ids
   */
  @Query(
      """
      SELECT DISTINCT m.category.id
      FROM MaterialPrice p
      JOIN p.material m
      JOIN p.terminal t
      WHERE m.category IS NOT NULL
      AND (t.hidden = false OR t.hidden IS NULL)
      AND (p.inventoryGradeBuy > 0 OR p.inventoryGradeSell > 0
           OR p.priceBuy > 0 OR p.priceSell > 0)
      """)
  Set<UUID> findTradedCategoryIds();

  /**
   * Returns every price row whose terminal supports cargo auto-load (i.e. usable as a profit-run
   * destination), eagerly joining material, its category and terminal so the profit calculator can
   * iterate without N+1 queries.
   */
  @Query(
      """
          SELECT p
          FROM MaterialPrice p
          JOIN FETCH p.material m
          LEFT JOIN FETCH m.category
          JOIN FETCH p.terminal t
          WHERE (t.hidden = false OR t.hidden IS NULL)
          AND t.isAutoLoad = true
      """)
  List<MaterialPrice> findAllAutoLoadPrices();

  /**
   * Same as {@link #findAllAutoLoadPrices} but restricted to terminals in the given star systems -
   * used when the profit run is constrained to a subset of the universe.
   */
  @Query(
      """
          SELECT p
          FROM MaterialPrice p
          JOIN FETCH p.material m
          LEFT JOIN FETCH m.category
          JOIN FETCH p.terminal t
          WHERE (t.hidden = false OR t.hidden IS NULL)
          AND t.isAutoLoad = true
          AND t.starSystemName IN :starSystems
      """)
  List<MaterialPrice> findAllAutoLoadPricesInSystems(
      @Param("starSystems") Collection<String> starSystems);

  /**
   * The (material, terminal) key and id of every commodity price row. One query for the whole
   * matrix; the UEX sync resolves "does this pair have a row yet" in memory instead of with a
   * lookup per row (BE-PERF-09).
   *
   * @return one (parent id, terminal id, row id) row per matrix row
   */
  @Query(
      """
      SELECT e.material.id AS parentId, e.terminal.id AS terminalId, e.id AS id FROM MaterialPrice
      e
      """)
  List<PairKeyRef> findPriceKeyRefs();

  /**
   * Returns the terminals with a commodity price on one of their sides.
   *
   * @return the UEX ids in their order
   */
  @Query(
      """
      SELECT DISTINCT t.idTerminal
      FROM MaterialPrice p
      JOIN p.terminal t
      WHERE t.idTerminal IS NOT NULL
      AND (p.priceBuy > 0 OR p.priceSell > 0)
      ORDER BY t.idTerminal
      """)
  List<Integer> findPricedTerminalUexIds();

  /**
   * Counts the priced sides of all rows by what UEX's price range tells about them: {@code
   * outdated} for a last report of another game version, {@code none} without a range, {@code flat}
   * for an equal lowest and highest price, else {@code moved}.
   *
   * @param liveVersion the live game version as UEX names it
   * @return the counts above 0
   */
  @Query(
      value =
          """
          SELECT side AS "side", state AS "state", COUNT(*) AS "sides"
          FROM (
            SELECT s.side,
                   CASE
                     WHEN p.game_version IS DISTINCT FROM CAST(:liveVersion AS TEXT) THEN 'outdated'
                     WHEN s.low IS NULL THEN 'none'
                     WHEN s.low = s.high THEN 'flat'
                     ELSE 'moved'
                   END AS state
            FROM material_price p
            CROSS JOIN LATERAL (
              VALUES ('buy', p.price_buy, p.range_buy_low, p.range_buy_high),
                     ('sell', p.price_sell, p.range_sell_low, p.range_sell_high)
            ) AS s (side, price, low, high)
            WHERE s.price > 0
          ) sides
          GROUP BY side, state
          """,
      nativeQuery = true)
  List<PriceRangeCount> countRangeStates(@Param("liveVersion") String liveVersion);
}
