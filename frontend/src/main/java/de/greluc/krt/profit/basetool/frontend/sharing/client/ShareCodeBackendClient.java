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

package de.greluc.krt.profit.basetool.frontend.sharing.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.sharing.model.ShareLookupDto;
import de.greluc.krt.profit.basetool.frontend.sharing.model.ShareLookupRequest;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/** Reads what a share code opens (REQ-TRADE-088). */
@Service
@RequiredArgsConstructor
public class ShareCodeBackendClient {

  private final BackendApiClient backendApiClient;

  /**
   * Resolves a code. Every call costs one lookup of the member's budget (REQ-TRADE-090).
   *
   * @param request the code as typed
   * @return the kind of share and its code
   */
  public ShareLookupDto lookUp(@NotNull ShareLookupRequest request) {
    return backendApiClient.post("/api/v1/share-codes/lookup", request, ShareLookupDto.class);
  }
}
