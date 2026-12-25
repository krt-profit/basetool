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

package de.greluc.krt.profit.basetool.frontend.supply.web;

import de.greluc.krt.profit.basetool.frontend.kernel.web.RememberedSwitch;
import de.greluc.krt.profit.basetool.frontend.supply.client.SupplyBackendClient;
import de.greluc.krt.profit.basetool.frontend.supply.model.SupplyStateDto;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Whether the supply surface is switched on (REQ-SUP-001); a failed read counts as off. */
@Component
public class SupplyFeatureState {

  private final RememberedSwitch surface;

  /**
   * Creates the state over the backend's switch.
   *
   * @param supplyClient reads the switch
   */
  public SupplyFeatureState(@NotNull SupplyBackendClient supplyClient) {
    surface =
        new RememberedSwitch(
            "supply",
            () -> {
              SupplyStateDto state = supplyClient.state();
              return state == null ? null : state.enabled();
            });
  }

  /**
   * Tells whether the supply entries are shown.
   *
   * @return {@code true} while the backend says the surface is on
   */
  public boolean enabled() {
    return surface.isOn();
  }

  /** Forgets the remembered answer, as an admin has just changed the switch. */
  public void evict() {
    surface.evict();
  }
}
