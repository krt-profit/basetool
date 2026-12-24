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

package de.greluc.krt.profit.basetool.ingest.contract;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;

/** How the gate refuses a request of an area whose {@link AreaSwitch} is off. */
@Getter
@RequiredArgsConstructor
public enum AreaRefusal {

  /**
   * The area is switched off for connected applications: {@code 503} with a wait, before the client
   * is looked up.
   */
  PAUSED(HttpStatus.SERVICE_UNAVAILABLE, "300", false),

  /**
   * The Basetool itself does not offer the area: {@code 404} without a wait, after the client and
   * its scope are checked.
   */
  ABSENT(HttpStatus.NOT_FOUND, null, true);

  /** The status of the refusal. */
  @NotNull private final HttpStatus status;

  /** The seconds of its {@code Retry-After}, or {@code null} for none. */
  @Nullable private final String retryAfterSeconds;

  /** Whether the client's own refusals, a missing scope included, come first. */
  private final boolean afterClientChecks;
}
