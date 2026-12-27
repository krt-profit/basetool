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

import de.greluc.krt.profit.basetool.backend.admin.api.ModuleOwnedSettings;
import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTool;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/** Reads the switch of the route tool (REQ-TRADE-167). */
@Component
@RequiredArgsConstructor
public class TradeRouteSwitch implements ModuleOwnedSettings, TradeRouteTool {

  /** System-setting key of the switch; an absent row means off. */
  static final String ENABLED_KEY = "traderoutes.enabled";

  private final SystemSettings settings;

  /**
   * Whether the route tool is switched on.
   *
   * @return {@code true} only when the setting holds {@code true}
   */
  @Override
  public boolean isEnabled() {
    return settings.getSettingValue(ENABLED_KEY).filter(TradeRouteSwitch::isOn).isPresent();
  }

  /**
   * Refuses a request while the route tool is switched off (REQ-TRADE-168).
   *
   * @throws TradeRouteProblemException with {@code TRADE_ROUTES_DISABLED} while it is off
   */
  public void requireEnabled() {
    if (!isEnabled()) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTES_DISABLED, "error.traderoute.disabled");
    }
  }

  /**
   * Reads a stored value of the switch.
   *
   * @param value the stored value
   * @return {@code true} only for {@code true}
   */
  static boolean isOn(@NotNull String value) {
    return value.strip().equals("true");
  }

  @NotNull
  @Unmodifiable
  @Override
  public Set<String> keys() {
    return Set.of(ENABLED_KEY);
  }
}
