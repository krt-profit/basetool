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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Starts a flight on a computed route. The server takes the route from the job; a body that brings
 * a plan of its own is refused (REQ-TRADE-134).
 *
 * @param startId the id the page made for this start; a repeated request carries the same one
 * @param jobId a route job of the caller that has ended and is still readable
 * @param routeIndex the route's place in its result, counted from zero
 * @param sourceKind what the job was opened from; {@code COMPUTED} without a value
 * @param savedRouteId the caller's saved route behind the job, for {@code SAVED} only
 * @param unitRouteId the unit route behind the job, for {@code UNIT} only
 * @param replacesFlightId the running flight to abandon, or {@code null}
 * @param unknown the fields nobody asked for
 */
public record FlightStartRequest(
    @NotNull UUID startId,
    @NotNull UUID jobId,
    @NotNull @Min(0) Integer routeIndex,
    @Nullable FlightSourceKind sourceKind,
    @Nullable UUID savedRouteId,
    @Nullable UUID unitRouteId,
    @Nullable UUID replacesFlightId,
    @JsonAnySetter @Schema(hidden = true) @Nullable @Size(max = 0) Map<String, Object> unknown) {

  /**
   * Whether the source is named in full.
   *
   * @return {@code true} when a saved or a unit route is named exactly for that kind
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "savedRouteId goes with sourceKind SAVED, unitRouteId with UNIT")
  public boolean isSourceNamed() {
    return (sourceKind == FlightSourceKind.SAVED) == (savedRouteId != null)
        && (sourceKind == FlightSourceKind.UNIT) == (unitRouteId != null);
  }

  /**
   * Whether the source is one a member's own flight can have.
   *
   * @return {@code false} for a mission route, whose fleet flies it through the mission
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "A mission flight starts from its mission route")
  public boolean isOwnFlight() {
    return sourceKind != FlightSourceKind.MISSION;
  }
}
