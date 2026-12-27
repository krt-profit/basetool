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
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Writes and reads the kept price reports in {@code trade_price_report} (REQ-TRADE-199). */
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
   * Deletes the reports from before a time.
   *
   * @param before the time
   * @return the number of deleted reports
   */
  @Modifying
  @Query(value = "DELETE FROM trade_price_report WHERE reported_at < :before", nativeQuery = true)
  int deleteReportedBefore(@Param("before") Instant before);

  /**
   * Reads the priced rows of some terminals with their ranges. The kept reports of a row count from
   * the latest of the given time and the first report of the row's game version; of a row of
   * another than the live version, also only those since the live version was first seen.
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
                 own.buy_low AS "ownBuyLow",
                 own.buy_high AS "ownBuyHigh",
                 own.buy_reports AS "ownBuyReports",
                 own.sell_low AS "ownSellLow",
                 own.sell_high AS "ownSellHigh",
                 own.sell_reports AS "ownSellReports"
          FROM material_price p
          CROSS JOIN LATERAL (
            SELECT MIN(r.price_buy) FILTER (WHERE r.price_buy > 0) AS buy_low,
                   MAX(r.price_buy) FILTER (WHERE r.price_buy > 0) AS buy_high,
                   COUNT(*) FILTER (WHERE r.price_buy > 0) AS buy_reports,
                   MIN(r.price_sell) FILTER (WHERE r.price_sell > 0) AS sell_low,
                   MAX(r.price_sell) FILTER (WHERE r.price_sell > 0) AS sell_high,
                   COUNT(*) FILTER (WHERE r.price_sell > 0) AS sell_reports
            FROM trade_price_report r
            WHERE r.material_price_id = p.id
              AND r.reported_at >= GREATEST(
                CAST(:since AS TIMESTAMPTZ),
                p.game_version_since,
                CASE
                  WHEN p.game_version = CAST(:liveVersion AS TEXT) THEN NULL
                  ELSE CAST(:liveSeenAt AS TIMESTAMPTZ)
                END)
          ) own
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
