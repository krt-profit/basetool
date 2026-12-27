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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.math.BigDecimal;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend's profit-calculation row for one material and the chosen ship,
 * relayed to the profit-calculation page's script.
 *
 * @param materialId the material's id
 * @param materialName the material's display name
 * @param minBuyPrice the lowest expected purchase price per SCU
 * @param maxSellPrice the highest expected sale price per SCU
 * @param profitPerScu the profit per SCU between the two
 * @param marginPercent the margin in percent
 * @param fullLoadCost the cost of a full load of the ship, or {@code null} while its capacity is
 *     unknown
 * @param maxProfitFullLoad the profit of a full load of the ship, or {@code null} while its
 *     capacity is unknown
 * @param buyTerminalName the cheapest buying terminal
 * @param buyTerminalLocation that terminal's location
 * @param sellTerminalName the best selling terminal
 * @param sellTerminalLocation that terminal's location
 * @param materialNameDe the material's German name, or {@code null} (REQ-P4K-023)
 * @param categoryId the id of the material's commodity category, or {@code null} without one
 * @param categoryName the name of the material's commodity category, or {@code null} without one
 */
@DtoMirror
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
    String buyTerminalLocation,
    String sellTerminalName,
    String sellTerminalLocation,
    @Nullable String materialNameDe,
    @Nullable UUID categoryId,
    @Nullable String categoryName) {

  /**
   * Creates a row without a German material name and without a category.
   *
   * @param materialId the material's id
   * @param materialName the material's name
   * @param minBuyPrice the lowest expected purchase price per SCU
   * @param maxSellPrice the highest expected sale price per SCU
   * @param profitPerScu the profit per SCU between the two
   * @param marginPercent the margin in percent
   * @param fullLoadCost the cost of a full load of the ship, or {@code null} while its capacity is
   *     unknown
   * @param maxProfitFullLoad the profit of a full load of the ship, or {@code null} while its
   *     capacity is unknown
   * @param buyTerminalName the cheapest buying terminal
   * @param buyTerminalLocation that terminal's location
   * @param sellTerminalName the best selling terminal
   * @param sellTerminalLocation that terminal's location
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
      String buyTerminalLocation,
      String sellTerminalName,
      String sellTerminalLocation) {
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
