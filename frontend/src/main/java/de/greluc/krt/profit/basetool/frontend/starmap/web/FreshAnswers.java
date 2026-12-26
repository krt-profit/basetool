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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.withBackendStatus;

import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

/** Hands out answers of the backend that no cache keeps. */
final class FreshAnswers {

  private FreshAnswers() {}

  /**
   * Hands out an answer of the backend that no cache keeps.
   *
   * @param read reads it
   * @param <T> the type of the answer
   * @return the answer
   * @throws ResponseStatusException {@code 502} when the backend sent none
   */
  @NotNull
  static <T> ResponseEntity<T> fresh(@NotNull Supplier<T> read) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(answered(read));
  }

  /**
   * Reads an answer of the backend.
   *
   * @param read reads it
   * @param <T> the type of the answer
   * @return the answer
   * @throws ResponseStatusException {@code 502} when the backend sent none
   */
  @NotNull
  static <T> T answered(@NotNull Supplier<T> read) {
    T answer = withBackendStatus(read);
    if (answer == null) {
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The backend sent no answer.");
    }
    return answer;
  }
}
