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
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentClass;
import de.greluc.krt.profit.basetool.backend.traderoute.api.CommodityWarning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a trade-route request can name (REQ-TXCH-007).
 *
 * @param dataVersion the data version it belongs to
 * @param starSystems the star systems
 * @param jumpConnections the jump connections
 * @param terminals the commodity terminals
 * @param categories the commodity categories
 * @param commodities the commodities
 * @param shipTypes the ship types that can fly a route
 * @param quantumDrives the quantum drives to choose from
 */
public record ExchangeTradeRouteCatalogDto(
    @NotNull String dataVersion,
    @NotNull List<ExchangeTradeSystemDto> starSystems,
    @NotNull List<ExchangeTradeJumpConnectionDto> jumpConnections,
    @NotNull List<ExchangeTradeTerminalDto> terminals,
    @NotNull List<ExchangeTradeCategoryDto> categories,
    @NotNull List<ExchangeTradeCommodityDto> commodities,
    @NotNull List<ExchangeTradeShipTypeDto> shipTypes,
    @NotNull List<ExchangeTradeQuantumDriveDto> quantumDrives) {

  /**
   * A star system.
   *
   * @param bt its Basetool id
   * @param uexId its UEX id, absent when it has none
   * @param name its short name
   */
  public record ExchangeTradeSystemDto(
      @NotNull UUID bt,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer uexId,
      @NotNull String name) {}

  /**
   * A jump connection.
   *
   * @param ends its two ends
   * @param largestShipSize the largest ship size that passes it, or {@code null} when unknown
   */
  public record ExchangeTradeJumpConnectionDto(
      @NotNull List<ExchangeTradeJumpEndDto> ends, @Nullable JumpTunnelSize largestShipSize) {}

  /**
   * One end of a jump connection.
   *
   * @param systemBt the star system
   * @param gateway the gateway
   */
  public record ExchangeTradeJumpEndDto(
      @NotNull UUID systemBt, @NotNull ExchangeTradePlaceDto gateway) {}

  /**
   * A commodity terminal.
   *
   * @param bt its Basetool id
   * @param uexId its UEX id, absent when it has none
   * @param name its short name
   * @param place the place it stands at
   * @param starSystemBt its star system, or {@code null} when unknown
   * @param locationKind the kind of place
   * @param loadingModes the ways to load cargo there
   * @param maxBoxScu the largest box in SCU, or {@code null} when unknown
   * @param refuelling whether ships can refuel there
   * @param armistice whether it lies in an armistice zone, or {@code null} when unknown
   * @param monitored whether it is monitored, or {@code null} when unknown
   */
  public record ExchangeTradeTerminalDto(
      @NotNull UUID bt,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer uexId,
      @NotNull String name,
      @NotNull ExchangeTradePlaceDto place,
      @Nullable UUID starSystemBt,
      @NotNull LocationKind locationKind,
      @NotNull List<LoadingMode> loadingModes,
      @Nullable Integer maxBoxScu,
      boolean refuelling,
      @Nullable Boolean armistice,
      @Nullable Boolean monitored) {}

  /**
   * A commodity category.
   *
   * @param bt its Basetool id
   * @param name its short name
   * @param parentBt the category above it, or {@code null} at the top
   */
  public record ExchangeTradeCategoryDto(
      @NotNull UUID bt, @NotNull String name, @Nullable UUID parentBt) {}

  /**
   * A commodity.
   *
   * @param bt its Basetool id
   * @param uexId its UEX id, absent when it has none
   * @param name its short name
   * @param categoryBt its category, or {@code null} without one
   * @param illegal whether trading it is illegal
   * @param warnings what to mind when hauling it
   */
  public record ExchangeTradeCommodityDto(
      @NotNull UUID bt,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer uexId,
      @NotNull String name,
      @Nullable UUID categoryBt,
      boolean illegal,
      @NotNull List<CommodityWarning> warnings) {}

  /**
   * A ship type.
   *
   * @param bt its Basetool id
   * @param uexId its UEX id, absent when it has none
   * @param name its short name
   * @param scu its cargo hold in SCU
   * @param defaultDriveBt the quantum drive it leaves the factory with, or {@code null} when
   *     unknown
   */
  public record ExchangeTradeShipTypeDto(
      @NotNull UUID bt,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer uexId,
      @NotNull String name,
      int scu,
      @Nullable UUID defaultDriveBt) {}

  /**
   * A quantum drive.
   *
   * @param bt its Basetool id
   * @param uexId its UEX id, absent when it has none
   * @param name its short name
   * @param size its size, or {@code null} when unknown
   * @param itemClass its component class, or {@code null} when unknown
   * @param grade its grade, or {@code null} when unknown
   */
  public record ExchangeTradeQuantumDriveDto(
      @NotNull UUID bt,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer uexId,
      @NotNull String name,
      @Nullable Integer size,
      @Nullable ShipComponentClass itemClass,
      @Nullable String grade) {}
}
