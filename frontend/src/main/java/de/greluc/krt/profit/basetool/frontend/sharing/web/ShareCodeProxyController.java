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

package de.greluc.krt.profit.basetool.frontend.sharing.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.sharing.client.ShareCodeBackendClient;
import de.greluc.krt.profit.basetool.frontend.sharing.model.ShareLookupRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Relays the lookup of a share code. The backend checks and counts. */
@Slf4j
@RestController
@RequestMapping("/api/proxy/share-codes")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ShareCodeProxyController {

  private final ShareCodeBackendClient shareCodes;

  /**
   * Tells what a code opens.
   *
   * @param request the code as typed
   * @return the kind of share and its code, or the backend's refusal
   */
  @PostMapping("/lookup")
  @NotNull
  public ResponseEntity<Object> lookUp(@RequestBody @NotNull ShareLookupRequest request) {
    return relay(
        log,
        "Looking up a share code",
        () ->
            ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(shareCodes.lookUp(request)));
  }
}
