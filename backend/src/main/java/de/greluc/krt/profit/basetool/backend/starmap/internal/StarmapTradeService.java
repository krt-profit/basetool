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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeReader;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/** Reads what the places of the starmap trade (REQ-MAP-017). */
@Service
@RequiredArgsConstructor
public class StarmapTradeService {

  private final StarmapPlaces places;
  private final MapTradeReader trade;

  /**
   * Reads the commodity terminals of a place.
   *
   * @param id the starmap object
   * @return its trade, or empty for an object that is not a place of the game on the starmap
   */
  @NotNull
  public Optional<StarmapTradeDto> read(@NotNull UUID id) {
    return places.inGame(id).map(trade::tradeAt).map(StarmapTradeDto::new);
  }
}
