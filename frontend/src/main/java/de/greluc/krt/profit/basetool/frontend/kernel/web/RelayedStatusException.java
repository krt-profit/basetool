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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import java.io.Serial;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;

/** A failed backend request as the page's own answer: its status and its {@code Retry-After}. */
class RelayedStatusException extends ResponseStatusException {

  @Serial private static final long serialVersionUID = 1L;

  private final HttpHeaders headers = new HttpHeaders();

  /**
   * Takes over what the backend answered.
   *
   * @param failure the failed request
   */
  RelayedStatusException(@NotNull BackendServiceException failure) {
    super(HttpStatusCode.valueOf(failure.getStatusCode()), "The backend request failed.", failure);
    if (failure.getCause() instanceof WebClientResponseException response) {
      String wait = response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER);
      if (wait != null) {
        headers.set(HttpHeaders.RETRY_AFTER, wait);
      }
    }
  }

  /**
   * Returns the headers the answer carries.
   *
   * @return {@code Retry-After} when the backend sent one
   */
  @Override
  @NotNull
  public HttpHeaders getHeaders() {
    return HttpHeaders.readOnlyHttpHeaders(headers);
  }
}
