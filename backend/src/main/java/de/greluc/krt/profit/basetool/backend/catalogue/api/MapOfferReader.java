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

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Finds the places in the game that trade a commodity or sell an item (REQ-MAP-024). */
public interface MapOfferReader {

  /**
   * Finds where a commodity is traded.
   *
   * @param materialId the commodity
   * @param side whether to buy or to sell it
   * @return the shown commodity terminals with a price for it, or empty for an unknown commodity
   */
  @NotNull
  Optional<MapGoodOffers> commodity(@NotNull UUID materialId, @NotNull MapTradeSide side);

  /**
   * Finds where an item is sold.
   *
   * @param itemId the item
   * @return the shown item terminals with a price for it and the shops whose list names it, those
   *     without a price; empty for an unknown item
   */
  @NotNull
  Optional<MapGoodOffers> item(@NotNull UUID itemId);
}
