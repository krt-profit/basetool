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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Where the items of one shop of the starmap are listed (REQ-MAP-018).
 *
 * @param id the shop's row
 * @param terminalId the UEX terminal that prices its items, or {@code null} without one
 * @param shopIds the game's shops whose known item lists belong to it
 */
public record MapShopStock(
    @NotNull UUID id, @Nullable UUID terminalId, @NotNull @Unmodifiable List<UUID> shopIds) {

  /** Copies the list. */
  public MapShopStock {
    shopIds = List.copyOf(shopIds);
  }
}
