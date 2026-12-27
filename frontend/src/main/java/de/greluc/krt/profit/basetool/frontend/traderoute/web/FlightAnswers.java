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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import de.greluc.krt.profit.basetool.frontend.traderoute.model.MemberFlight;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;

/** Answers of the relays of a flight. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class FlightAnswers {

  /**
   * Answers with a flight that may not run, which no browser keeps.
   *
   * @param flight the flight
   * @return the flight, or {@code 204} without one
   */
  @NotNull
  static ResponseEntity<Object> running(@NotNull Optional<MemberFlight> flight) {
    return flight
        .<ResponseEntity<Object>>map(FlightAnswers::fresh)
        .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
  }

  /**
   * Answers with something no browser keeps.
   *
   * @param body what the backend answered
   * @return the answer
   */
  @NotNull
  static ResponseEntity<Object> fresh(@NotNull Object body) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
  }
}
