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

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a route request can name, by ids.
 *
 * @param dataVersion the data version it belongs to
 * @param starSystemIds the star systems
 * @param connections the jump connections
 * @param terminals the commodity terminals
 * @param categoryIds the commodity categories
 * @param commodities the commodities
 * @param shipTypes the ship types that can fly a route
 * @param quantumDriveIds the quantum drives a member can choose
 */
public record TradeRouteCatalogue(
    @NotNull String dataVersion,
    @NotNull @Unmodifiable Set<UUID> starSystemIds,
    @NotNull @Unmodifiable List<Connection> connections,
    @NotNull @Unmodifiable List<Terminal> terminals,
    @NotNull @Unmodifiable Set<UUID> categoryIds,
    @NotNull @Unmodifiable List<Commodity> commodities,
    @NotNull @Unmodifiable List<OfferedShipType> shipTypes,
    @NotNull @Unmodifiable Set<UUID> quantumDriveIds) {

  /** Copies the lists and sets. */
  public TradeRouteCatalogue {
    starSystemIds = Set.copyOf(starSystemIds);
    connections = List.copyOf(connections);
    terminals = List.copyOf(terminals);
    categoryIds = Set.copyOf(categoryIds);
    commodities = List.copyOf(commodities);
    shipTypes = List.copyOf(shipTypes);
    quantumDriveIds = Set.copyOf(quantumDriveIds);
  }

  /**
   * A jump connection.
   *
   * @param ends its two gateways
   * @param largestShipSize the largest ship size that passes it, or {@code null} when unknown
   */
  public record Connection(
      @NotNull JumpConnection ends, @Nullable JumpTunnelSize largestShipSize) {}

  /**
   * A commodity terminal.
   *
   * @param id its id
   * @param starSystemId its star system, or {@code null} when it lies in no known one
   * @param placeId the starmap object of its place, or {@code null} when it is linked to none
   * @param locationKind the kind of place it stands at
   * @param loadingModes the ways to load cargo there
   * @param maxContainerScu the largest box it handles in SCU, or {@code null} when unknown
   * @param refuelling whether ships can refuel there
   * @param armistice whether it lies in an armistice zone, or {@code null} when unknown
   * @param monitored whether it is monitored, or {@code null} when unknown
   */
  public record Terminal(
      @NotNull UUID id,
      @Nullable UUID starSystemId,
      @Nullable UUID placeId,
      @NotNull LocationKind locationKind,
      @NotNull @Unmodifiable Set<LoadingMode> loadingModes,
      @Nullable Integer maxContainerScu,
      boolean refuelling,
      @Nullable Boolean armistice,
      @Nullable Boolean monitored) {

    /** Copies the loading modes. */
    public Terminal {
      loadingModes = Set.copyOf(loadingModes);
    }
  }

  /**
   * A commodity.
   *
   * @param id its id
   * @param illegal whether trading it is illegal
   * @param warnings what to mind when hauling it
   */
  public record Commodity(
      @NotNull UUID id, boolean illegal, @NotNull @Unmodifiable Set<CommodityWarning> warnings) {

    /** Copies the warnings. */
    public Commodity {
      warnings = Set.copyOf(warnings);
    }
  }

  /**
   * A ship type.
   *
   * @param id its id
   * @param scu its cargo hold in SCU
   * @param defaultDriveId the quantum drive it leaves the factory with, or {@code null} when
   *     unknown
   */
  public record OfferedShipType(@NotNull UUID id, int scu, @Nullable UUID defaultDriveId) {}
}
