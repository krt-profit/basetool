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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradeShipEntryDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** The bodies that open a saved or a shared route (REQ-TXCH-014). */
public final class ExchangeTradeRouteOpenDto {

  private static final int MAX_CODE = 64;

  private ExchangeTradeRouteOpenDto() {}

  /**
   * Opens a saved route.
   *
   * @param savedRouteId the saved route
   * @param ships the ships to count with, or {@code null} for the route's own
   */
  public record ExchangeTradeRouteOpenSavedDto(
      @NotNull UUID savedRouteId,
      @Nullable @Size(min = 1, max = RouteRequestLimits.MAX_SHIPS)
          List<@NotNull @Valid ExchangeTradeShipEntryDto> ships) {}

  /**
   * Opens a shared route.
   *
   * @param code the share code as typed
   * @param ships the ships to count with, or {@code null} for the shared ones
   */
  public record ExchangeTradeRouteOpenSharedDto(
      @NotBlank @Size(max = MAX_CODE) String code,
      @Nullable @Size(min = 1, max = RouteRequestLimits.MAX_SHIPS)
          List<@NotNull @Valid ExchangeTradeShipEntryDto> ships) {

    /**
     * Names the type without the code (REQ-TRADE-089).
     *
     * @return a fixed text
     */
    @Override
    public @org.jetbrains.annotations.NotNull String toString() {
      return "ExchangeTradeRouteOpenSharedDto[***]";
    }
  }
}
