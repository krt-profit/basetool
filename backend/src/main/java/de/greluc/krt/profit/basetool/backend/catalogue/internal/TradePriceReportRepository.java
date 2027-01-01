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
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Keeps public observations (REQ-DATA-030) separate from the prices used for ranges
 * (REQ-TRADE-199).
 */
interface TradePriceReportRepository extends Repository<MaterialPrice, UUID> {

  /**
   * Keeps the last report of some price rows, unless it is kept already, too old or without a
   * price. Pending changes of the rows are flushed first.
   *
   * @param priceIds the price rows
   * @param since the oldest report that is kept
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          INSERT INTO trade_price_report (material_price_id, reported_at, price_buy, price_sell)
          SELECT p.id, p.date_modified, p.price_buy, p.price_sell
          FROM material_price p
          WHERE p.id IN (:priceIds)
            AND p.date_modified >= :since
            AND (p.price_buy > 0 OR p.price_sell > 0)
          ON CONFLICT DO NOTHING
          """,
      nativeQuery = true)
  void keepLastReports(@Param("priceIds") Collection<UUID> priceIds, @Param("since") Instant since);

  /**
   * Compares each flushed price with its latest observation while that receipt is in the window.
   *
   * @param priceIds locked or newly inserted price rows
   * @param received when the chunk first saw this state
   * @param since the oldest receipt that still counts
   * @param live live version known to the price job
   * @param liveSince start of that version's uninterrupted run
   */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO trade_market_observation (
            first_seen_at, material_price_id, terminal_id, material_id, reported_at,
            live_version, live_since, game_version, game_version_since,
            price_buy, price_sell, price_buy_avg, price_sell_avg,
            scu_buy, scu_sell, scu_sell_stock, scu_buy_avg, scu_sell_avg, scu_sell_stock_avg,
            inventory_grade_buy, inventory_grade_sell, container_sizes
          )
          SELECT :received, incoming.*
          FROM (
            SELECT p.id, p.terminal_id, p.material_id, p.date_modified,
                   CAST(:live AS TEXT), CAST(:liveSince AS TIMESTAMPTZ),
                   p.game_version, p.game_version_since,
                   p.price_buy, p.price_sell, p.price_buy_avg, p.price_sell_avg,
                   p.scu_buy, p.scu_sell, p.scu_sell_stock,
                   p.scu_buy_avg, p.scu_sell_avg, p.scu_sell_stock_avg,
                   p.inventory_grade_buy, p.inventory_grade_sell, p.container_sizes
              FROM material_price p WHERE p.id IN (:priceIds)
          ) incoming
          LEFT JOIN LATERAL (
            SELECT o.first_seen_at,
                   ROW(o.material_price_id, o.terminal_id, o.material_id, o.reported_at,
                       o.live_version, o.live_since, o.game_version, o.game_version_since,
                       o.price_buy, o.price_sell, o.price_buy_avg, o.price_sell_avg,
                       o.scu_buy, o.scu_sell, o.scu_sell_stock,
                       o.scu_buy_avg, o.scu_sell_avg, o.scu_sell_stock_avg,
                       o.inventory_grade_buy, o.inventory_grade_sell, o.container_sizes) AS quote
              FROM trade_market_observation o
             WHERE o.material_price_id = incoming.id
             ORDER BY o.observation_id DESC LIMIT 1
          ) previous ON previous.first_seen_at >= :since
          WHERE incoming IS DISTINCT FROM previous.quote
          """,
      nativeQuery = true)
  void keepMarketChanges(
      @Param("priceIds") Collection<UUID> priceIds,
      @Param("received") Instant received,
      @Param("since") Instant since,
      @Param("live") @Nullable String live,
      @Param("liveSince") @Nullable Instant liveSince);

  /**
   * Removes market observations outside the receipt window.
   *
   * @param before the exclusive cutoff
   * @return the number of deleted observations
   */
  @Modifying
  @Query(
      value = "DELETE FROM trade_market_observation WHERE first_seen_at < :before",
      nativeQuery = true)
  int deleteReceivedBefore(@Param("before") Instant before);

  /**
   * Deletes the reports from before a time.
   *
   * @param before the time
   * @return the number of deleted reports
   */
  @Modifying
  @Query(value = "DELETE FROM trade_price_report WHERE reported_at < :before", nativeQuery = true)
  int deleteReportedBefore(@Param("before") Instant before);

  /**
   * Reads the last known prices of some commodities at a terminal.
   *
   * @param terminalId the terminal
   * @param commodityIds the commodities
   * @return one row per commodity the terminal has a price row for
   */
  @Query(
      """
      SELECT p.id AS priceId, p.material.id AS commodityId, p.priceBuy AS priceBuy,
             p.priceSell AS priceSell
      FROM MaterialPrice p
      WHERE p.terminal.id = :terminalId AND p.material.id IN :commodityIds
      """)
  List<LastPriceRow> findLastPrices(
      @Param("terminalId") UUID terminalId, @Param("commodityIds") Collection<UUID> commodityIds);

  /**
   * Widens the price span of members on one day, or starts it.
   *
   * @param priceId the price row
   * @param side {@code BUY} or {@code SELL}
   * @param day the UTC day
   * @param lowest the lowest price of the new ones
   * @param highest the highest price of the new ones
   */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO trade_price_member_day AS d (material_price_id, side, day, lowest, highest)
          VALUES (:priceId, :side, :day, :lowest, :highest)
          ON CONFLICT (material_price_id, side, day) DO UPDATE
          SET lowest = LEAST(d.lowest, EXCLUDED.lowest),
              highest = GREATEST(d.highest, EXCLUDED.highest)
          """,
      nativeQuery = true)
  void widenMemberDay(
      @Param("priceId") UUID priceId,
      @Param("side") String side,
      @Param("day") LocalDate day,
      @Param("lowest") BigDecimal lowest,
      @Param("highest") BigDecimal highest);

  /**
   * Deletes the price spans of members up to a day.
   *
   * @param day the last UTC day that goes
   * @return the number of deleted spans
   */
  @Modifying
  @Query(value = "DELETE FROM trade_price_member_day WHERE day <= :day", nativeQuery = true)
  int deleteMemberDaysUpTo(@Param("day") LocalDate day);

  /**
   * Reads the priced rows of some terminals with their ranges. The kept reports of a row count from
   * the latest of the given time and the first report of the row's game version; of a row of
   * another than the live version, also only those since the live version was first seen. A day of
   * members' prices counts when all of it lies after that time.
   *
   * @param terminalIds the terminals
   * @param since the earliest report that may count
   * @param liveVersion the live game version, or {@code null} while it is unknown
   * @param liveSeenAt when the live version was first seen, or {@code null} while it is unknown
   * @return the rows
   */
  @Query(
      value =
          """
          SELECT p.terminal_id AS "terminalId",
                 p.material_id AS "commodityId",
                 p.game_version AS "gameVersion",
                 p.date_modified AS "reportedAt",
                 p.range_buy_low AS "uexBuyLow",
                 p.range_buy_high AS "uexBuyHigh",
                 p.range_sell_low AS "uexSellLow",
                 p.range_sell_high AS "uexSellHigh",
                 LEAST(own.buy_low, members.buy_low) AS "ownBuyLow",
                 GREATEST(own.buy_high, members.buy_high) AS "ownBuyHigh",
                 own.buy_reports AS "ownBuyReports",
                 LEAST(own.sell_low, members.sell_low) AS "ownSellLow",
                 GREATEST(own.sell_high, members.sell_high) AS "ownSellHigh",
                 own.sell_reports AS "ownSellReports"
          FROM material_price p
          CROSS JOIN LATERAL (
            SELECT GREATEST(
              CAST(:since AS TIMESTAMPTZ),
              p.game_version_since,
              CASE
                WHEN p.game_version = CAST(:liveVersion AS TEXT)
                  AND p.game_version_since IS NOT NULL THEN NULL
                ELSE CAST(:liveSeenAt AS TIMESTAMPTZ)
              END) AS since
          ) counting
          CROSS JOIN LATERAL (
            SELECT MIN(r.price_buy) FILTER (WHERE r.price_buy > 0) AS buy_low,
                   MAX(r.price_buy) FILTER (WHERE r.price_buy > 0) AS buy_high,
                   COUNT(*) FILTER (WHERE r.price_buy > 0) AS buy_reports,
                   MIN(r.price_sell) FILTER (WHERE r.price_sell > 0) AS sell_low,
                   MAX(r.price_sell) FILTER (WHERE r.price_sell > 0) AS sell_high,
                   COUNT(*) FILTER (WHERE r.price_sell > 0) AS sell_reports
            FROM trade_price_report r
            WHERE r.material_price_id = p.id
              AND r.reported_at >= counting.since
          ) own
          CROSS JOIN LATERAL (
            SELECT MIN(d.lowest) FILTER (WHERE d.side = 'BUY') AS buy_low,
                   MAX(d.highest) FILTER (WHERE d.side = 'BUY') AS buy_high,
                   MIN(d.lowest) FILTER (WHERE d.side = 'SELL') AS sell_low,
                   MAX(d.highest) FILTER (WHERE d.side = 'SELL') AS sell_high
            FROM trade_price_member_day d
            WHERE d.material_price_id = p.id
              AND CAST(d.day AS TIMESTAMP) AT TIME ZONE 'UTC' >= counting.since
          ) members
          WHERE p.terminal_id IN (:terminalIds)
            AND (p.price_buy > 0 OR p.price_sell > 0)
          """,
      nativeQuery = true)
  List<TradePriceRangeRow> findRanges(
      @Param("terminalIds") Collection<UUID> terminalIds,
      @Param("since") Instant since,
      @Param("liveVersion") @Nullable String liveVersion,
      @Param("liveSeenAt") @Nullable Instant liveSeenAt);
}
