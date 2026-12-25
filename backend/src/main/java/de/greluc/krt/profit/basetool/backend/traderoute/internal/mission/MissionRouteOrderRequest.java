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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Sets the order of a mission's routes (REQ-TRADE-098).
 *
 * @param routesVersion the counter of the order the caller last saw; a stale one is a 409
 * @param routeIds every route of the mission in its new order
 */
public record MissionRouteOrderRequest(
    @NotNull @Min(0) Long routesVersion,
    @NotNull @Size(max = MissionRouteService.MAX_PER_MISSION) List<@NotNull UUID> routeIds) {

  /**
   * Whether each route has one place.
   *
   * @return {@code true} when no route is named twice
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "Each route has one place in the order")
  public boolean isEachRouteOnce() {
    return FleetUnits.areAllDifferent(routeIds);
  }
}
