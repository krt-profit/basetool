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

import com.fasterxml.jackson.annotation.JsonProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ExpectedPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategoryDto;
import java.math.BigDecimal;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * One material price row of the material matrix at a single terminal.
 *
 * <p>{@code planetName} is the effective planet (direct, via moon, or via a like-named orbit), or
 * {@code null} for a terminal not attached to any planet.
 *
 * @param priceBuy the last reported price the terminal charges per SCU
 * @param priceSell the last reported price the terminal pays per SCU
 * @param materialNameDe the material's German name, or {@code null} (REQ-P4K-023)
 * @param expectedPriceBuy the {@link ExpectedPrice} of a purchase per SCU, or {@code null} when the
 *     terminal sells none
 * @param expectedPriceSell the {@link ExpectedPrice} of a sale per SCU, or {@code null} when the
 *     terminal buys none
 */
public record MaterialMatrixItemDto(
    UUID materialId,
    String materialName,
    @JsonProperty("isIllegal") Boolean isIllegal,
    @JsonProperty("isVolatileQt") Boolean isVolatileQt,
    @JsonProperty("isVolatileTime") Boolean isVolatileTime,
    @Nullable MaterialCategoryDto category,
    UUID terminalId,
    String terminalName,
    String terminalNickname,
    String starSystemName,
    BigDecimal priceBuy,
    BigDecimal priceSell,
    String cityName,
    String spaceStationName,
    String outpostName,
    String planetName,
    Boolean isJumpPoint,
    Boolean hasLoadingDock,
    Boolean isAutoLoad,
    @Nullable String materialNameDe,
    @Nullable BigDecimal expectedPriceBuy,
    @Nullable BigDecimal expectedPriceSell) {
  /**
   * Creates a matrix row without a German material name and without UEX averages.
   *
   * @param materialId material id
   * @param materialName material name
   * @param isIllegal contraband flag
   * @param isVolatileQt quick-decay flag
   * @param isVolatileTime time-decay flag
   * @param category the material's category, or {@code null}
   * @param terminalId terminal id
   * @param terminalName terminal display name
   * @param terminalNickname terminal short name
   * @param starSystemName parent star system
   * @param priceBuy last reported buy price at the terminal
   * @param priceSell last reported sell price at the terminal
   * @param cityName parent city, if any
   * @param spaceStationName parent space station, if any
   * @param outpostName parent outpost, if any
   * @param planetName effective planet name, or {@code null}
   * @param isJumpPoint whether the parent station is a jump point
   * @param hasLoadingDock whether the terminal has a loading dock
   * @param isAutoLoad whether the terminal supports automatic cargo loading
   */
  public MaterialMatrixItemDto(
      UUID materialId,
      String materialName,
      Boolean isIllegal,
      Boolean isVolatileQt,
      Boolean isVolatileTime,
      @Nullable MaterialCategoryDto category,
      UUID terminalId,
      String terminalName,
      String terminalNickname,
      String starSystemName,
      BigDecimal priceBuy,
      BigDecimal priceSell,
      String cityName,
      String spaceStationName,
      String outpostName,
      String planetName,
      Boolean isJumpPoint,
      Boolean hasLoadingDock,
      Boolean isAutoLoad) {
    this(
        materialId,
        materialName,
        isIllegal,
        isVolatileQt,
        isVolatileTime,
        category,
        terminalId,
        terminalName,
        terminalNickname,
        starSystemName,
        priceBuy,
        priceSell,
        cityName,
        spaceStationName,
        outpostName,
        planetName,
        isJumpPoint,
        hasLoadingDock,
        isAutoLoad,
        null,
        ExpectedPrice.of(priceBuy, null),
        ExpectedPrice.of(priceSell, null));
  }

  /**
   * Convenience constructor used by JPA tuple-mapping queries that surface the {@code
   * MaterialCategory} fields as flat columns; wraps them into a {@link MaterialCategoryDto} and
   * derives the expected prices.
   *
   * @param materialId material id
   * @param materialName material display name
   * @param isIllegal contraband flag
   * @param isVolatileQt quick-decay flag
   * @param isVolatileTime time-decay flag
   * @param categoryId category id (may be {@code null})
   * @param categoryName category name (may be {@code null})
   * @param categoryVersion category optimistic-lock version (may be {@code null})
   * @param terminalId terminal id
   * @param terminalName terminal display name
   * @param terminalNickname terminal short name
   * @param starSystemName parent star system
   * @param priceBuy last reported buy price at the terminal
   * @param priceSell last reported sell price at the terminal
   * @param cityName parent city, if any
   * @param spaceStationName parent space station, if any
   * @param outpostName parent outpost, if any
   * @param planetName effective planet name (direct, via moon, or via like-named orbit); {@code
   *     null} when the terminal is not attached to a planet
   * @param isJumpPoint whether the parent station is a jump point
   * @param hasLoadingDock whether the terminal has a loading dock
   * @param isAutoLoad whether the terminal supports automatic cargo loading
   * @param materialNameDe the material's German name, or {@code null}
   * @param priceBuyAvg UEX's average purchase price per SCU, or {@code null}
   * @param priceSellAvg UEX's average sale price per SCU, or {@code null}
   */
  public MaterialMatrixItemDto(
      UUID materialId,
      String materialName,
      Boolean isIllegal,
      Boolean isVolatileQt,
      Boolean isVolatileTime,
      UUID categoryId,
      String categoryName,
      Long categoryVersion,
      UUID terminalId,
      String terminalName,
      String terminalNickname,
      String starSystemName,
      BigDecimal priceBuy,
      BigDecimal priceSell,
      String cityName,
      String spaceStationName,
      String outpostName,
      String planetName,
      Boolean isJumpPoint,
      Boolean hasLoadingDock,
      Boolean isAutoLoad,
      @Nullable String materialNameDe,
      @Nullable BigDecimal priceBuyAvg,
      @Nullable BigDecimal priceSellAvg) {
    this(
        materialId,
        materialName,
        isIllegal,
        isVolatileQt,
        isVolatileTime,
        categoryId != null
            ? new MaterialCategoryDto(categoryId, categoryName, categoryVersion)
            : null,
        terminalId,
        terminalName,
        terminalNickname,
        starSystemName,
        priceBuy,
        priceSell,
        cityName,
        spaceStationName,
        outpostName,
        planetName,
        isJumpPoint,
        hasLoadingDock,
        isAutoLoad,
        materialNameDe,
        ExpectedPrice.of(priceBuy, priceBuyAvg),
        ExpectedPrice.of(priceSell, priceSellAvg));
  }
}
