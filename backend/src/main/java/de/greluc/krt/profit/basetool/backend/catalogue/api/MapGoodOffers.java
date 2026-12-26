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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Where a commodity or an item is traded.
 *
 * @param name its English name
 * @param nameDe its German game name, or {@code null}
 * @param offers the terminals and shops that trade it, several at one place included
 */
public record MapGoodOffers(
    @NotNull String name, @Nullable String nameDe, @NotNull @Unmodifiable List<MapOffer> offers) {

  /** Copies the list. */
  public MapGoodOffers {
    offers = List.copyOf(offers);
  }
}
