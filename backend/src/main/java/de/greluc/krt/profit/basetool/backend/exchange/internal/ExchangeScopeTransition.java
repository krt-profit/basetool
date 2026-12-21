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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Tells whether the catalogue scope transition still runs (REQ-CATX-028). */
@Component
@RequiredArgsConstructor
public class ExchangeScopeTransition {

  /** The end of the transition. */
  private final ExchangeScopeTransitionProperties properties;

  /** The time source the end is compared with. */
  private final Clock clock;

  /**
   * Tells whether the transition still runs.
   *
   * @return {@code true} before the configured end
   */
  public boolean open() {
    return clock.instant().isBefore(properties.end());
  }
}
