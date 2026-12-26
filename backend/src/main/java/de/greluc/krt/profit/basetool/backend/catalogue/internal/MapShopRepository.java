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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Reads the items of the starmap's shops (REQ-MAP-018). Every list of ids is a {@code uuid[]}
 * literal ({@link de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral}).
 */
interface MapShopRepository extends Repository<GameItem, UUID> {

  /** Whether UEX reports a price in the row {@code p}. */
  String PRICED = " (p.price_buy > 0 OR p.price_sell > 0) ";

  /** The priced and the known items of one shop, and those that match the search. */
  String ITEMS_OF_SHOP =
      " FROM game_item gi LEFT JOIN game_item_price p ON p.game_item_id = gi.id"
          + " AND p.terminal_id = CAST(:terminalId AS UUID) AND"
          + PRICED
          + "WHERE gi.p4k_deleted_at IS NULL AND gi.p4k_hidden_at IS NULL"
          + " AND (p.id IS NOT NULL OR EXISTS ("
          + "SELECT 1 FROM shop_item si WHERE si.game_item_id = gi.id"
          + " AND si.shop_id = ANY(CAST(:shopIds AS UUID[]))))"
          + " AND (CAST(:pattern AS TEXT) IS NULL"
          + " OR LOWER(gi.name) LIKE CAST(:pattern AS TEXT) ESCAPE '\\'"
          + " OR LOWER(gi.name_de) LIKE CAST(:pattern AS TEXT) ESCAPE '\\')";

  /**
   * Counts the items of some shops, each item once per shop.
   *
   * @param terminalIds the terminals that price items, also the shops' ids
   * @param rowIds the shop each entry of {@code shopIds} belongs to, in the same order
   * @param shopIds the game's shops with a known item list
   * @return one row per shop with at least one item
   */
  @Query(
      value =
          "SELECT listed.row_id AS id, COUNT(*) AS items FROM ("
              + "SELECT p.terminal_id AS row_id, p.game_item_id FROM game_item_price p"
              + " WHERE p.terminal_id = ANY(CAST(:terminalIds AS UUID[])) AND"
              + PRICED
              + "UNION SELECT l.row_id, si.game_item_id FROM unnest(CAST(:rowIds AS UUID[]),"
              + " CAST(:shopIds AS UUID[])) AS l(row_id, shop_id) JOIN shop_item si ON si.shop_id ="
              + " l.shop_id) listed JOIN game_item gi ON gi.id = listed.game_item_id WHERE"
              + " gi.p4k_deleted_at IS NULL AND gi.p4k_hidden_at IS NULL GROUP BY listed.row_id",
      nativeQuery = true)
  List<CountRow> countItems(
      @Param("terminalIds") String terminalIds,
      @Param("rowIds") String rowIds,
      @Param("shopIds") String shopIds);

  /**
   * Pages the items of one shop, those with a price first and then by name.
   *
   * @param terminalId the terminal that prices items, or {@code null}
   * @param shopIds the game's shops with a known item list
   * @param pattern a lower-case {@code LIKE} pattern with escaped wildcards, or {@code null}
   * @param page the page, without a sort
   * @return the items
   */
  @Query(
      value =
          "SELECT gi.id AS id, gi.name AS name, gi.name_de AS nameDe, p.price_buy AS buyPrice,"
              + " p.price_sell AS sellPrice, p.date_modified AS reportedAt"
              + ITEMS_OF_SHOP
              + " ORDER BY p.id IS NULL, LOWER(gi.name), gi.id",
      countQuery = "SELECT COUNT(*)" + ITEMS_OF_SHOP,
      nativeQuery = true)
  Page<ItemRow> findItems(
      @Param("terminalId") @Nullable UUID terminalId,
      @Param("shopIds") String shopIds,
      @Param("pattern") @Nullable String pattern,
      Pageable page);

  /** How many items a shop lists. */
  interface CountRow {

    /**
     * Returns the shop.
     *
     * @return its row's id
     */
    UUID getId();

    /**
     * Returns the number of its items.
     *
     * @return at least one
     */
    int getItems();
  }

  /** An item of a shop. */
  interface ItemRow {

    /**
     * Returns the item.
     *
     * @return its id
     */
    UUID getId();

    /**
     * Returns the item's name.
     *
     * @return its English name
     */
    String getName();

    /**
     * Returns the item's German name.
     *
     * @return the game's name, or {@code null}
     */
    @Nullable
    String getNameDe();

    /**
     * Returns what a member pays.
     *
     * @return the price; {@code null} or zero when none is known
     */
    @Nullable
    Double getBuyPrice();

    /**
     * Returns what a member gets.
     *
     * @return the price; {@code null} or zero when none is known
     */
    @Nullable
    Double getSellPrice();

    /**
     * Returns when the prices were reported.
     *
     * @return seconds since the epoch, or {@code null}
     */
    @Nullable
    Long getReportedAt();
  }
}
