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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ExpectedPrice;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Data transfer record carrying Material Price payload.
 *
 * @param id the price row
 * @param terminalName the terminal trading the material
 * @param priceBuy the last reported price the terminal charges per SCU
 * @param priceSell the last reported price the terminal pays per SCU
 * @param scuBuy the SCU the terminal has for sale
 * @param scuSell the SCU the terminal buys
 * @param inventoryGradeBuy UEX's inventory grade 0-7 of the terminal's sale to the member, 0 not
 *     traded and 1 out of stock, or {@code null} when unknown (REQ-TRADE-003)
 * @param inventoryGradeSell UEX's inventory grade 0-7 of the terminal's purchase from the member, 0
 *     not traded and 7 without demand, or {@code null} when unknown (REQ-TRADE-003)
 * @param priceBuyAvg UEX's average purchase price per SCU, or {@code null}
 * @param priceSellAvg UEX's average sale price per SCU, or {@code null}
 * @param scuBuyAvg UEX's average SCU on sale, or {@code null}
 * @param scuSellAvg UEX's average SCU the terminal buys, or {@code null}
 * @param scuSellStockAvg UEX's average SCU of the terminal's sell stock, or {@code null}
 * @param containerSizes SCU container sizes the terminal handles for the material, or {@code null}
 *     when UEX lists none
 * @param uexUpdatedAt when UEX last updated this terminal's price, or {@code null} when UEX
 *     reported no time (REQ-UI-015)
 * @param expectedPriceBuy the {@link ExpectedPrice} of a purchase per SCU, or {@code null} when the
 *     terminal sells none
 * @param expectedPriceSell the {@link ExpectedPrice} of a sale per SCU, or {@code null} when the
 *     terminal buys none
 */
public record MaterialPriceDto(
    UUID id,
    String terminalName,
    BigDecimal priceBuy,
    BigDecimal priceSell,
    Long scuBuy,
    Long scuSell,
    @Nullable Integer inventoryGradeBuy,
    @Nullable Integer inventoryGradeSell,
    @Nullable BigDecimal priceBuyAvg,
    @Nullable BigDecimal priceSellAvg,
    @Nullable Long scuBuyAvg,
    @Nullable Long scuSellAvg,
    @Nullable Long scuSellStockAvg,
    @Nullable List<Integer> containerSizes,
    @Nullable Instant uexUpdatedAt,
    @Nullable BigDecimal expectedPriceBuy,
    @Nullable BigDecimal expectedPriceSell) {

  /**
   * Creates a price row from the stored columns and derives both expected prices.
   *
   * @param id the price row
   * @param terminalName the terminal trading the material
   * @param priceBuy the last reported price the terminal charges per SCU
   * @param priceSell the last reported price the terminal pays per SCU
   * @param scuBuy the SCU the terminal has for sale
   * @param scuSell the SCU the terminal buys
   * @param inventoryGradeBuy UEX's inventory grade of the terminal's sale, or {@code null}
   * @param inventoryGradeSell UEX's inventory grade of the terminal's purchase, or {@code null}
   * @param priceBuyAvg UEX's average purchase price per SCU, or {@code null}
   * @param priceSellAvg UEX's average sale price per SCU, or {@code null}
   * @param scuBuyAvg UEX's average SCU on sale, or {@code null}
   * @param scuSellAvg UEX's average SCU the terminal buys, or {@code null}
   * @param scuSellStockAvg UEX's average SCU of the terminal's sell stock, or {@code null}
   * @param containerSizes SCU container sizes the terminal handles, or {@code null}
   * @param uexUpdatedAt when UEX last updated this terminal's price, or {@code null}
   */
  public MaterialPriceDto(
      UUID id,
      String terminalName,
      BigDecimal priceBuy,
      BigDecimal priceSell,
      Long scuBuy,
      Long scuSell,
      @Nullable Integer inventoryGradeBuy,
      @Nullable Integer inventoryGradeSell,
      @Nullable BigDecimal priceBuyAvg,
      @Nullable BigDecimal priceSellAvg,
      @Nullable Long scuBuyAvg,
      @Nullable Long scuSellAvg,
      @Nullable Long scuSellStockAvg,
      @Nullable List<Integer> containerSizes,
      @Nullable Instant uexUpdatedAt) {
    this(
        id,
        terminalName,
        priceBuy,
        priceSell,
        scuBuy,
        scuSell,
        inventoryGradeBuy,
        inventoryGradeSell,
        priceBuyAvg,
        priceSellAvg,
        scuBuyAvg,
        scuSellAvg,
        scuSellStockAvg,
        containerSizes,
        uexUpdatedAt,
        ExpectedPrice.of(priceBuy, priceBuyAvg),
        ExpectedPrice.of(priceSell, priceSellAvg));
  }
}
