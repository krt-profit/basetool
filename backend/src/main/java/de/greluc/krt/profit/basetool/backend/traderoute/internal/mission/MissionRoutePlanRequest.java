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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Plans a mission route's cargo with another fleet or other stop times; nothing is stored
 * (REQ-TRADE-099).
 *
 * @param fleet the units that fly, or {@code null} for the route's stored fleet
 * @param stopTimes the stop times, or {@code null} for the route's own
 */
public record MissionRoutePlanRequest(
    @Nullable @Size(min = 1, max = RouteRequestLimits.MAX_SHIPS)
        List<@NotNull @Valid MissionFleetEntry> fleet,
    @Nullable @Valid RouteStopTimes stopTimes) {

  /**
   * Whether each unit joins once.
   *
   * @return {@code true} when no two entries name the same unit
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "A mission unit joins a fleet only once")
  public boolean isEachUnitOnce() {
    return FleetUnits.areDistinct(fleet);
  }
}
