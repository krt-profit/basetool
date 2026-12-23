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

package de.greluc.krt.profit.basetool.frontend.starmap.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapPlaceDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapTradeDto;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Typed backend client of the starmap (REQ-MAP-013), over {@link BackendApiClient}. */
@Service
@RequiredArgsConstructor
public class StarmapPageBackendClient {

  private static final String PLACE = "/api/v1/starmap/places/{id}";
  private static final String TRADE = PLACE + "/trade";

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads every star system with its map objects from the frontend's own catalogue.
   *
   * @return the starmap, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapResponse starmap() {
    return backendApiClient.getCached(CachedCatalog.STARMAP, StarmapResponse.class);
  }

  /**
   * Reads the head and the overview of a place.
   *
   * @param id the starmap object
   * @return the place, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapPlaceDto place(@NotNull UUID id) {
    return backendApiClient.get(PLACE, StarmapPlaceDto.class, id);
  }

  /**
   * Reads what a place trades.
   *
   * @param id the starmap object
   * @return its commodity terminals, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapTradeDto trade(@NotNull UUID id) {
    return backendApiClient.get(TRADE, StarmapTradeDto.class, id);
  }
}
