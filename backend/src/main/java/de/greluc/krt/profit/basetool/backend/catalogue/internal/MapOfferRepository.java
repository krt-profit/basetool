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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads who trades one commodity or one item (REQ-MAP-024). */
interface MapOfferRepository extends Repository<MaterialPrice, UUID> {

  /**
   * Reads the names of a commodity of the game.
   *
   * @param id the commodity
   * @return its names, or empty when the last import has none
   */
  @Query(
      """
      SELECT m.name AS name, m.nameDe AS nameDe FROM Material m
      WHERE m.id = :id AND m.p4kDeletedAt IS NULL AND m.p4kHiddenAt IS NULL
      """)
  Optional<GoodRow> findCommodity(@Param("id") UUID id);

  /**
   * Reads the names of an item of the game.
   *
   * @param id the item
   * @return its names, or empty when the last import has none
   */
  @Query(
      """
      SELECT i.name AS name, i.nameDe AS nameDe FROM GameItem i
      WHERE i.id = :id AND i.p4kDeletedAt IS NULL AND i.p4kHiddenAt IS NULL
      """)
  Optional<GoodRow> findItem(@Param("id") UUID id);

  /**
   * Reads the prices of a commodity.
   *
   * @param id the commodity
   * @return one row per terminal with a price
   */
  @Query(
      """
      SELECT p.terminal.id AS terminalId, p.priceBuy AS priceBuy, p.priceSell AS priceSell,
        p.priceBuyAvg AS priceBuyAvg, p.priceSellAvg AS priceSellAvg, p.dateModified AS reportedAt
      FROM MaterialPrice p
      WHERE p.material.id = :id AND (p.priceBuy > 0 OR p.priceSell > 0)
      """)
  List<CommodityPriceRow> findCommodityPrices(@Param("id") UUID id);

  /**
   * Reads what an item costs.
   *
   * @param id the item
   * @return one row per terminal that sells it at a price
   */
  @Query(
      """
      SELECT p.terminal.id AS terminalId, p.priceBuy AS priceBuy, p.dateModified AS reportedAt
      FROM GameItemPrice p WHERE p.gameItem.id = :id AND p.priceBuy > 0
      """)
  List<ItemPriceRow> findItemPrices(@Param("id") UUID id);

  /**
   * Finds the shops whose list names an item.
   *
   * @param id the item
   * @return the shops
   */
  @Query("SELECT s.shopId FROM ShopItem s WHERE s.gameItemId = :id")
  List<UUID> findShopsWith(@Param("id") UUID id);

  /**
   * Keeps the objects that are still in the game.
   *
   * @param ids the starmap objects; never empty
   * @return those the last import has
   */
  @Query(
      """
      SELECT o.id FROM StarmapObject o
      WHERE o.id IN :ids AND o.p4kDeletedAt IS NULL AND o.p4kHiddenAt IS NULL
      """)
  List<UUID> findInGame(@Param("ids") Collection<UUID> ids);

  /** The names of a commodity or an item. */
  interface GoodRow {

    /**
     * Returns the English name.
     *
     * @return the name
     */
    String getName();

    /**
     * Returns the German game name.
     *
     * @return the name, or {@code null}
     */
    @Nullable
    String getNameDe();
  }

  /** The prices of a commodity at a terminal. */
  interface CommodityPriceRow {

    /**
     * Returns the terminal.
     *
     * @return its id
     */
    UUID getTerminalId();

    /**
     * Returns what a member last paid.
     *
     * @return the last reported price per SCU; {@code null} or zero when the terminal sells none
     */
    @Nullable
    BigDecimal getPriceBuy();

    /**
     * Returns what a member last got.
     *
     * @return the last reported price per SCU; {@code null} or zero when the terminal buys none
     */
    @Nullable
    BigDecimal getPriceSell();

    /**
     * Returns what a member pays on average.
     *
     * @return UEX's average price per SCU; {@code null} or zero when UEX has none
     */
    @Nullable
    BigDecimal getPriceBuyAvg();

    /**
     * Returns what a member gets on average.
     *
     * @return UEX's average price per SCU; {@code null} or zero when UEX has none
     */
    @Nullable
    BigDecimal getPriceSellAvg();

    /**
     * Returns when UEX's data was reported.
     *
     * @return the time, or {@code null}
     */
    @Nullable
    Instant getReportedAt();
  }

  /** The price of an item at a terminal. */
  interface ItemPriceRow {

    /**
     * Returns the terminal.
     *
     * @return its id
     */
    UUID getTerminalId();

    /**
     * Returns what a member pays.
     *
     * @return the price, above zero
     */
    double getPriceBuy();

    /**
     * Returns when the price was reported.
     *
     * @return seconds since the epoch, or {@code null}
     */
    @Nullable
    Long getReportedAt();
  }
}
