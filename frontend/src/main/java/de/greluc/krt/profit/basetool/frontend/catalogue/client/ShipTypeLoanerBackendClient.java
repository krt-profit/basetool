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

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeLoanerPairDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/** Typed backend client of the loaner pairs the column „Loaner" of {@code /ship-data} shows. */
@Service
@RequiredArgsConstructor
public class ShipTypeLoanerBackendClient {

  /** The route of the pairs, shaped by the caller's role in the backend. */
  static final String LOANER_PAIRS_URI = "/api/v1/ship-types/loaner-pairs";

  private static final ParameterizedTypeReference<List<ShipTypeLoanerPairDto>> PAIRS =
      new ParameterizedTypeReference<>() {};

  /** The backend seam the read goes through. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads every loaner pair in one call (REQ-ADMIN-001): for a member the pairs that grant now, for
   * an administrator every pair of the tab „Paare" with its mark.
   *
   * @return the pairs, empty when the backend sent no body
   */
  @NotNull
  public List<ShipTypeLoanerPairDto> pairs() {
    return Objects.requireNonNullElse(backendApiClient.get(LOANER_PAIRS_URI, PAIRS), List.of());
  }
}
