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

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** The bodies and answers of the stop-rating writes (REQ-TXCH-017). */
public final class ExchangeStopRatingWriteDto {

  private ExchangeStopRatingWriteDto() {}

  /**
   * Reports what the member observed at a stop.
   *
   * @param scale the scale
   * @param terminal the terminal; danger rates the place it stands at
   * @param commodity the commodity, for availability only
   * @param side the terminal's side, for availability only
   * @param value one of the scale's steps
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record ExchangeStopRatingNewDto(
      @NotNull RatingScale scale,
      @NotNull @Valid ExchangeTradeRefDto terminal,
      @Nullable @Valid ExchangeTradeRefDto commodity,
      @Nullable TradeSide side,
      @NotNull Integer value) {

    /**
     * Checks that commodity and side are there for availability only.
     *
     * @return {@code false} for a missing or a surplus one
     */
    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "Availability alone rates a commodity on one side")
    public boolean isComplete() {
      boolean offer = scale == RatingScale.AVAILABILITY;
      return scale == null || (offer == (commodity != null) && offer == (side != null));
    }
  }

  /**
   * The deleted report.
   *
   * @param id the id it had
   */
  public record ExchangeStopRatingDeletedDto(@org.jetbrains.annotations.NotNull UUID id) {}
}
