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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Reads the terminals, commodities and filter values trade routes are planned on. */
public interface TradeCatalogueReader {

  /**
   * Reads the star systems that are open in the live game.
   *
   * @return their ids
   */
  @NotNull
  @Unmodifiable
  Set<UUID> liveStarSystemIds();

  /**
   * Reads what star systems are called.
   *
   * @param ids the ids to look up
   * @return the names by id; an id that names no system is left out
   */
  @NotNull
  @Unmodifiable
  Map<UUID, String> starSystemNames(@NotNull Set<UUID> ids);

  /**
   * Reads every commodity terminal of the live game that no admin hid.
   *
   * @return the terminals, in no particular order
   */
  @NotNull
  @Unmodifiable
  List<TradeTerminalFacts> terminals();

  /**
   * Tells which terminals exist, whether they are offered or not.
   *
   * @param ids the ids to look up, at least one
   * @return those that name a terminal
   */
  @NotNull
  @Unmodifiable
  Set<UUID> knownTerminalIds(@NotNull Set<UUID> ids);

  /**
   * Tells which commodities exist, whether they are offered or not.
   *
   * @param ids the ids to look up, at least one
   * @return those that name a commodity
   */
  @NotNull
  @Unmodifiable
  Set<UUID> knownCommodityIds(@NotNull Set<UUID> ids);

  /**
   * Reads the resource groups a commodity filter offers (REQ-P4K-025).
   *
   * @return their ids
   */
  @NotNull
  @Unmodifiable
  Set<UUID> resourceGroupIds();

  /**
   * Reads the groups a member picks commodities by: those with a commodity a visible terminal
   * trades, in the group itself or in a subgroup.
   *
   * @return the groups, each followed by its subgroups
   */
  @NotNull
  @Unmodifiable
  List<TradingCategoryDto> tradingCategories();

  /**
   * Reads every commodity the pickers offer.
   *
   * @return the commodities, in no particular order
   */
  @NotNull
  @Unmodifiable
  List<TradeCommodityFacts> commodities();

  /**
   * Reads every price row that names a price, whether its terminal and commodity are offered or
   * not.
   *
   * @return the rows, by terminal and then by commodity
   */
  @NotNull
  @Unmodifiable
  List<TradeOfferFacts> offers();

  /**
   * Counts the rows of {@link #offers()} by the time UEX reported them.
   *
   * @param freshSince from when on a row is fresh
   * @param staleSince from when on an older row is stale, not after {@code freshSince}
   * @return the counts
   */
  @NotNull
  PriceRowAges priceRowAges(@NotNull Instant freshSince, @NotNull Instant staleSince);

  /**
   * Tells when the prices were last synced in full, also when that changed none of them. What a
   * transaction reads beside it holds at least the prices of that sync.
   *
   * @return when the last successful run finished, or {@code null} when none is recorded
   */
  @Nullable
  Instant pricesSyncedAt();

  /**
   * Reads the game's values of automatic cargo loading.
   *
   * @return the values of the live records, each absent one {@code null}
   */
  @NotNull
  CargoLoadingFacts cargoLoading();
}
