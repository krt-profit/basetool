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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Reads the switch of the route tool (REQ-TRADE-167). */
@Component
@RequiredArgsConstructor
class TradeRouteSwitch {

  /** System-setting key of the switch; an absent row means off. */
  static final String ENABLED_KEY = "traderoutes.enabled";

  private final SystemSettings settings;

  /**
   * Whether the route tool is switched on.
   *
   * @return {@code true} only when the setting holds {@code true}
   */
  boolean isEnabled() {
    return settings
        .getSettingValue(ENABLED_KEY)
        .map(String::strip)
        .filter("true"::equals)
        .isPresent();
  }
}
