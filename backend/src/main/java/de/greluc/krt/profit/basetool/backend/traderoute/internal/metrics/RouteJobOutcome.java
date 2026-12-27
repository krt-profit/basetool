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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics;

import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/** How a route job ended (REQ-TRADE-178). */
public enum RouteJobOutcome {

  /** Its own computation finished. */
  COMPLETED,

  /** The deadline cut its own computation. */
  DEADLINE,

  /** The member stopped it. */
  STOPPED,

  /** A newer search replaced it, or newer jobs of the member pushed it out. */
  DISCARDED,

  /** Its worker gave no sign of life for too long, or its replica shut down. */
  LEASE_EXPIRED,

  /** Its own computation finished and refused the edit instead of answering with a route. */
  NOT_FITTING,

  /** Its own computation broke off. */
  FAILED,

  /** A finished equal computation answered it. */
  CACHE_HIT,

  /** It took part in a running equal computation. */
  JOINED;

  /**
   * Returns the metric label.
   *
   * @return the {@code outcome} label
   */
  @NotNull
  String label() {
    return name().toLowerCase(Locale.ROOT);
  }
}
