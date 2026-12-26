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

import java.math.BigDecimal;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What members rated a place, a terminal or an offer, naming no member (REQ-TXCH-005). There is one
 * only once enough members rated (REQ-TRADE-125).
 *
 * @param value the mean with one decimal, or the reliability in whole percent
 * @param members how many members rated
 * @param ageDays the age of the newest rating in days
 * @param distribution how the ratings spread, or {@code null} while fewer members rated than it
 *     takes to show that
 */
public record ExchangeTradeRatingDto(
    @NotNull BigDecimal value,
    int members,
    int ageDays,
    @Nullable List<ExchangeTradeRatingShareDto> distribution) {

  /**
   * The share of one step of the scale.
   *
   * @param value the step
   * @param percent its share
   */
  public record ExchangeTradeRatingShareDto(int value, @NotNull BigDecimal percent) {}
}
