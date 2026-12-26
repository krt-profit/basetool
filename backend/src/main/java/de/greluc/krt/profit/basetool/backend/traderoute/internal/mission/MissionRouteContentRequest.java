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

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Replaces the stored plan of a mission route by a computed route (REQ-TRADE-100, REQ-TRADE-106).
 *
 * @param source the job and the route in it, or the route's running flight, whose fleet has to be
 *     the stored one
 * @param contentVersion the counter the caller last saw; a stale one is a 409
 * @param fleet the mission units in the order of the computed ships, or {@code null} for the units
 *     of the stored fleet that still have a ship
 * @param unknown the fields nobody asked for
 */
public record MissionRouteContentRequest(
    @NotNull @Valid RouteBase source,
    @NotNull @Min(0) Long contentVersion,
    @Nullable @Size(min = 1, max = RouteRequestLimits.MAX_SHIPS) List<@NotNull UUID> fleet,
    @JsonAnySetter @Schema(hidden = true) @Nullable @Size(max = 0) Map<String, Object> unknown) {

  /**
   * Whether each unit joins once.
   *
   * @return {@code true} when the fleet names no unit twice
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "A mission unit joins a fleet only once")
  public boolean isEachUnitOnce() {
    return FleetUnits.areAllDifferent(fleet);
  }
}
