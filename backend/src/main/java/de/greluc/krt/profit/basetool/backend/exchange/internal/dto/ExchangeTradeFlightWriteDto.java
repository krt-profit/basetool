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

import com.fasterxml.jackson.annotation.JsonInclude;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeStepMarkDto;
import de.greluc.krt.profit.basetool.backend.kernel.DtoConstraints;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.Nullable;

/** The bodies and answers of the flight writes of a client (REQ-TXCH-018). */
@UtilityClass
public class ExchangeTradeFlightWriteDto {

  /** The highest price of one SCU, beyond every price of the game. */
  private static final long HIGHEST_PRICE = 999_999_999L;

  /**
   * Starts a flight on a route a job of the client found.
   *
   * @param startId the id the client made for this start and sends with every repeat
   * @param jobId the job
   * @param routeIndex the route's index in its result
   */
  public record ExchangeTradeFlightStartDto(
      @NotNull UUID startId, @NotNull UUID jobId, @NotNull @Min(0) Integer routeIndex) {}

  /**
   * Moves the convoy one step.
   *
   * @param flightId the flight the client sees
   * @param fromStep the step it is at
   * @param toStep the step it takes
   * @param stepCounter the counter of the steps the client sees
   */
  public record ExchangeTradeFlightPositionDto(
      @NotNull UUID flightId,
      @NotNull @Min(0) Integer fromStep,
      @NotNull @Min(0) Integer toStep,
      @NotNull @Min(0) Integer stepCounter) {}

  /**
   * Ticks or unticks a loading job.
   *
   * @param ticked whether it is done
   * @param actualScu what was traded, or {@code null} for the planned quantity
   * @param actualPrice the price of one SCU, or {@code null} for the planned one
   * @param version the counter of the loading job
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record ExchangeTradeFlightTickDto(
      @NotNull Boolean ticked,
      @Nullable @Min(0) @Max(RouteRequestLimits.MAX_HOLD_SCU) Integer actualScu,
      @Nullable @Min(1) @Max(HIGHEST_PRICE) Long actualPrice,
      @NotNull @Min(0) Long version) {}

  /**
   * Replaces every mark of the flight.
   *
   * @param flightId the flight the client sees
   * @param marks the marks
   * @param routeCounter the counter of the route
   */
  public record ExchangeTradeFlightMarksDto(
      @NotNull UUID flightId,
      @NotNull @Size(max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeStepMarkDto> marks,
      @NotNull @Min(0) Long routeCounter) {}

  /**
   * Undoes or repeats an edit, or ends the flight.
   *
   * @param flightId the flight the client sees
   * @param routeCounter the counter of the route
   */
  public record ExchangeTradeFlightCounterDto(
      @NotNull UUID flightId, @NotNull @Min(0) Long routeCounter) {}

  /**
   * Names an entry of the flight history that was made or deleted.
   *
   * @param historyId the entry
   */
  public record ExchangeTradeFlightEntryDto(@NotNull UUID historyId) {}
}
