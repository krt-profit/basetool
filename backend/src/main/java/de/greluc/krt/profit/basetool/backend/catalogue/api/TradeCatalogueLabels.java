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

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Reads what the terminals, commodities and map objects of a route are called. */
public interface TradeCatalogueLabels {

  /**
   * Reads what terminals are called, whether they are offered or not.
   *
   * @param ids the ids to look up
   * @return the labels by id; an id that names no terminal is left out
   */
  @NotNull
  @Unmodifiable
  Map<UUID, TradeTerminalLabel> terminalLabels(@NotNull Set<UUID> ids);

  /**
   * Reads what commodities are called, whether they are offered or not.
   *
   * @param ids the ids to look up
   * @return the names by id; an id that names no commodity is left out
   */
  @NotNull
  @Unmodifiable
  Map<UUID, String> commodityNames(@NotNull Set<UUID> ids);

  /**
   * Reads what the objects of the starmap are called that a member may see.
   *
   * @param ids the ids to look up
   * @return the labels by id; an object that is not visible is left out
   */
  @NotNull
  @Unmodifiable
  Map<UUID, TradeMapLabel> visibleMapObjects(@NotNull Set<UUID> ids);
}
