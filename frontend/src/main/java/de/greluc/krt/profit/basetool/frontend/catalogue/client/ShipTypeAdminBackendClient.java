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

package de.greluc.krt.profit.basetool.frontend.catalogue.client;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Typed backend client of the administrator's writes on a ship type of {@code /ship-data}. */
@Service
@RequiredArgsConstructor
public class ShipTypeAdminBackendClient {

  /** The backend seam every write goes through. */
  private final BackendApiClient backendApiClient;

  /**
   * Sets a ship type's concept-ship override (REQ-P4K-081).
   *
   * @param id the ship type
   * @param request the override wanted and the counter the page last showed
   * @return the ship type after the change, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipTypeDto setConceptOverride(@NotNull UUID id, @NotNull ConceptOverrideRequest request) {
    return backendApiClient.put(
        "/api/v1/ship-types/{id}/concept-override", request, ShipTypeDto.class, id);
  }
}
