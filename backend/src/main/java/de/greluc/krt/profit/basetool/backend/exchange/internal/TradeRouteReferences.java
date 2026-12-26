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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRefDto;
import de.greluc.krt.profit.basetool.backend.travel.api.AvoidedConnection;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Turns the references of a trade-route request into Basetool ids. */
interface TradeRouteReferences {

  /**
   * Resolves a reference.
   *
   * @param kind what it names
   * @param pointer the JSON pointer of the reference in the client's request
   * @param reference the reference
   * @return the row's Basetool id
   */
  @NotNull
  UUID idOf(
      @NotNull CatalogueTradeKind kind,
      @NotNull String pointer,
      @NotNull ExchangeTradeRefDto reference);

  /**
   * Notes where the request names a row of the member by its own id.
   *
   * @param pointer the JSON pointer of the id in the client's request
   * @param id the id
   * @return the same id
   */
  @NotNull
  UUID ownId(@NotNull String pointer, @NotNull UUID id);

  /**
   * Finds the jump connections between two star systems.
   *
   * @param pointer the JSON pointer of the pair in the client's request
   * @param system one star system
   * @param otherSystem the other star system
   * @return the connections
   */
  @NotNull
  Set<AvoidedConnection> connections(
      @NotNull String pointer, @NotNull UUID system, @NotNull UUID otherSystem);
}
