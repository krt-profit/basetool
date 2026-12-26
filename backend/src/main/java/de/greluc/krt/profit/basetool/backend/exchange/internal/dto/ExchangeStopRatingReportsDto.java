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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The member's own reports (REQ-TXCH-017).
 *
 * @param items the reports that still count, the newest first
 */
public record ExchangeStopRatingReportsDto(@NotNull List<ExchangeStopRatingReportDto> items) {

  /**
   * One report.
   *
   * @param id its id
   * @param scale the scale
   * @param place the place, or {@code null} for another scale or when nothing names it
   * @param terminal the terminal, or {@code null} for danger or when it is gone
   * @param commodity the commodity, or {@code null} for another scale or when it is gone
   * @param side the side, or {@code null} for another scale
   * @param value the value
   * @param reportedAt when it was made
   * @param weightPercent how much it still weighs
   * @param countsUntil until when it counts unless a patch change ends it earlier
   */
  public record ExchangeStopRatingReportDto(
      @NotNull UUID id,
      @NotNull RatingScale scale,
      @Nullable ExchangeTradePlaceDto place,
      @Nullable ExchangeTradeNamedDto terminal,
      @Nullable ExchangeTradeNamedDto commodity,
      @Nullable TradeSide side,
      int value,
      @NotNull Instant reportedAt,
      int weightPercent,
      @NotNull Instant countsUntil) {}
}
