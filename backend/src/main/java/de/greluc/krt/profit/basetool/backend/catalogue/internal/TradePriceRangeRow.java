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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A price row with UEX's range of the last month and the range of the kept reports and members'
 * prices, per side.
 */
interface TradePriceRangeRow {

  /**
   * Returns the terminal.
   *
   * @return its id
   */
  UUID getTerminalId();

  /**
   * Returns the commodity.
   *
   * @return its id
   */
  UUID getCommodityId();

  /**
   * Returns the game version of the last report.
   *
   * @return the version, or {@code null} while it is unknown
   */
  @Nullable
  String getGameVersion();

  /**
   * Returns the time of the last report.
   *
   * @return the time, or {@code null} when UEX sent none
   */
  @Nullable
  Instant getReportedAt();

  /**
   * Returns UEX's lowest price where the member buys.
   *
   * @return the price, or {@code null} without a range
   */
  @Nullable
  BigDecimal getUexBuyLow();

  /**
   * Returns UEX's highest price where the member buys.
   *
   * @return the price, or {@code null} without a range
   */
  @Nullable
  BigDecimal getUexBuyHigh();

  /**
   * Returns UEX's lowest price where the member sells.
   *
   * @return the price, or {@code null} without a range
   */
  @Nullable
  BigDecimal getUexSellLow();

  /**
   * Returns UEX's highest price where the member sells.
   *
   * @return the price, or {@code null} without a range
   */
  @Nullable
  BigDecimal getUexSellHigh();

  /**
   * Returns the lowest kept price where the member buys.
   *
   * @return the price, or {@code null} without one that counts
   */
  @Nullable
  BigDecimal getOwnBuyLow();

  /**
   * Returns the highest kept price where the member buys.
   *
   * @return the price, or {@code null} without one that counts
   */
  @Nullable
  BigDecimal getOwnBuyHigh();

  /**
   * Returns how many kept reports name a price where the member buys.
   *
   * @return the number
   */
  long getOwnBuyReports();

  /**
   * Returns the lowest kept price where the member sells.
   *
   * @return the price, or {@code null} without one that counts
   */
  @Nullable
  BigDecimal getOwnSellLow();

  /**
   * Returns the highest kept price where the member sells.
   *
   * @return the price, or {@code null} without one that counts
   */
  @Nullable
  BigDecimal getOwnSellHigh();

  /**
   * Returns how many kept reports name a price where the member sells.
   *
   * @return the number
   */
  long getOwnSellReports();
}
