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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.uex;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Builder;
import org.jetbrains.annotations.Nullable;

/**
 * Inbound JSON record for the price range of a row of UEX Corp's {@code /commodities_prices}
 * (REQ-TRADE-198). UEX sends 0 for a side without a price.
 *
 * @param idCommodity the UEX commodity id
 * @param commodityName the commodity's name at UEX
 * @param idTerminal the UEX terminal id
 * @param buyLow the lowest price of the last month where the member buys
 * @param buyHigh the highest price of the last month where the member buys
 * @param sellLow the lowest price of the last month where the member sells
 * @param sellHigh the highest price of the last month where the member sells
 * @param gameVersion the game version of the row's last report
 * @param dateModified the time of the row's last report, in epoch seconds
 */
@Builder
public record UexCommodityPriceRangeDto(
    @JsonProperty("id_commodity") Integer idCommodity,
    @JsonProperty("commodity_name") String commodityName,
    @JsonProperty("id_terminal") Integer idTerminal,
    @JsonProperty("price_buy_min_month") BigDecimal buyLow,
    @JsonProperty("price_buy_max_month") BigDecimal buyHigh,
    @JsonProperty("price_sell_min_month") BigDecimal sellLow,
    @JsonProperty("price_sell_max_month") BigDecimal sellHigh,
    @JsonProperty("game_version") String gameVersion,
    @JsonProperty("date_modified") Long dateModified) {

  /**
   * Returns the time of the row's last report.
   *
   * @return the time, or {@code null} when UEX sent none
   */
  @Nullable
  public Instant reportedAt() {
    return dateModified == null ? null : Instant.ofEpochSecond(dateModified);
  }
}
