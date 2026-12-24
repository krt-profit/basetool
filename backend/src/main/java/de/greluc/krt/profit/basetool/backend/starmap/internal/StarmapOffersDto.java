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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The places that trade a commodity or sell an item (REQ-MAP-024).
 *
 * @param name its English name
 * @param nameDe its German game name, or {@code null}
 * @param offers one offer per place, the best price first, then expired and unknown ones
 */
public record StarmapOffersDto(
    @NotNull String name,
    @Nullable String nameDe,
    @NotNull @Unmodifiable List<StarmapOfferDto> offers) {

  /** Copies the list. */
  public StarmapOffersDto {
    offers = List.copyOf(offers);
  }
}
