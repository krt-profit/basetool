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
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * One material's best trade route for a ship: the cheapest purchase, the best sale and the
 * terminals that offer them.
 *
 * @param materialId the material's id
 * @param materialName the material's name
 * @param minBuyPrice the lowest expected purchase price per SCU (REQ-DATA-030)
 * @param maxSellPrice the highest expected sale price per SCU (REQ-DATA-030)
 * @param profitPerScu {@code maxSellPrice - minBuyPrice}, negative for a loss
 * @param marginPercent the profit per SCU as a percentage of the purchase price
 * @param fullLoadCost the purchase price of a full load of the ship, or {@code null} while its
 *     capacity is unknown
 * @param maxProfitFullLoad the profit of a full load of the ship, or {@code null} while its
 *     capacity is unknown
 * @param buyTerminalName the terminal selling at {@code minBuyPrice}; the first by name on a tie
 * @param buyTerminalLocation that terminal's planet or star system, then its city, station or
 *     outpost; {@code null} when the terminal names no place
 * @param sellTerminalName the terminal buying at {@code maxSellPrice}; the first by name on a tie
 * @param sellTerminalLocation that terminal's location, built like {@code buyTerminalLocation}
 * @param materialNameDe the material's German name, or {@code null} (REQ-P4K-023)
 * @param categoryId the id of the material's commodity category, or {@code null} without one
 * @param categoryName the name of the material's commodity category, or {@code null} without one
 */
public record ProfitCalculationDto(
    UUID materialId,
    String materialName,
    BigDecimal minBuyPrice,
    BigDecimal maxSellPrice,
    BigDecimal profitPerScu,
    BigDecimal marginPercent,
    @Nullable BigDecimal fullLoadCost,
    @Nullable BigDecimal maxProfitFullLoad,
    String buyTerminalName,
    @Nullable String buyTerminalLocation,
    String sellTerminalName,
    @Nullable String sellTerminalLocation,
    @Nullable String materialNameDe,
    @Nullable UUID categoryId,
    @Nullable String categoryName) {
  /**
   * Creates a trade route without a German material name and without a category.
   *
   * @param materialId the material's id
   * @param materialName the material's name
   * @param minBuyPrice the lowest expected purchase price per SCU (REQ-DATA-030)
   * @param maxSellPrice the highest expected sale price per SCU (REQ-DATA-030)
   * @param profitPerScu {@code maxSellPrice - minBuyPrice}, negative for a loss
   * @param marginPercent the profit per SCU as a percentage of the purchase price
   * @param fullLoadCost the purchase price of a full load of the ship, or {@code null} while its
   *     capacity is unknown
   * @param maxProfitFullLoad the profit of a full load of the ship, or {@code null} while its
   *     capacity is unknown
   * @param buyTerminalName the terminal selling at {@code minBuyPrice}
   * @param buyTerminalLocation that terminal's location, or {@code null}
   * @param sellTerminalName the terminal buying at {@code maxSellPrice}
   * @param sellTerminalLocation that terminal's location, or {@code null}
   */
  public ProfitCalculationDto(
      UUID materialId,
      String materialName,
      BigDecimal minBuyPrice,
      BigDecimal maxSellPrice,
      BigDecimal profitPerScu,
      BigDecimal marginPercent,
      @Nullable BigDecimal fullLoadCost,
      @Nullable BigDecimal maxProfitFullLoad,
      String buyTerminalName,
      @Nullable String buyTerminalLocation,
      String sellTerminalName,
      @Nullable String sellTerminalLocation) {
    this(
        materialId,
        materialName,
        minBuyPrice,
        maxSellPrice,
        profitPerScu,
        marginPercent,
        fullLoadCost,
        maxProfitFullLoad,
        buyTerminalName,
        buyTerminalLocation,
        sellTerminalName,
        sellTerminalLocation,
        null,
        null,
        null);
  }
}
