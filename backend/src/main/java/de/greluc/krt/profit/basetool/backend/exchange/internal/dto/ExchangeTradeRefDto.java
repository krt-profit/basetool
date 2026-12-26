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
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A reference of a trade-route request to a catalogue row, by one of its two ids (REQ-TXCH-004).
 *
 * @param bt the Basetool id, or {@code null} when it is named by its UEX id
 * @param uexId the UEX id, or {@code null} when it is named by its Basetool id
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeTradeRefDto(@Nullable UUID bt, @Nullable Integer uexId) {

  /**
   * Names a row by its Basetool id.
   *
   * @param bt the id
   * @return the reference
   */
  public static ExchangeTradeRefDto of(UUID bt) {
    return new ExchangeTradeRefDto(bt, null);
  }

  /**
   * Checks that exactly one id is given.
   *
   * @return whether the reference is well-formed
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "A reference carries either bt or uexId")
  public boolean isOneId() {
    return (bt == null) != (uexId == null);
  }
}
