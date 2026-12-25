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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import org.jetbrains.annotations.Nullable;

/**
 * Ticks or unticks a loading job (REQ-TRADE-139).
 *
 * @param ticked whether the job is done
 * @param scu what was traded, or {@code null} for the planned quantity; ignored when unticking
 * @param price the aUEC per SCU, or {@code null} for the planned price; ignored when unticking
 * @param version the version of the job the caller sees
 */
public record FlightTickRequest(
    @NotNull Boolean ticked,
    @Nullable @Min(0) @Max(RouteRequestLimits.MAX_HOLD_SCU) Integer scu,
    @Nullable @DecimalMin("0.01") @Digits(integer = FlightTickRequest.PRICE_DIGITS, fraction = 2)
        BigDecimal price,
    @NotNull @Min(0) Long version) {

  /** The most digits of a price before the point, beyond every price of the game. */
  static final int PRICE_DIGITS = 9;
}
