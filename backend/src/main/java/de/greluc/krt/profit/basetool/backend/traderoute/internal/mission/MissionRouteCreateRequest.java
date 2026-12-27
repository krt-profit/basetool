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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteLabel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;

/**
 * Pulls a copy of a route into a mission (REQ-TRADE-097). The server takes the route from its
 * source; a body that brings anything of its own is refused.
 *
 * @param routesVersion the counter of the mission's route order the caller last saw
 * @param source the job and the route in it, or {@code null} for another source
 * @param savedRouteId a saved route of the caller, or {@code null}
 * @param unitRouteId a unit route the caller reads, or {@code null}
 * @param shareCode the code of a shared route as typed, or {@code null}; no rule refuses its text
 * @param fleet the mission units in the order of the computed ships, only with {@code source};
 *     {@code null} to choose the fleet later
 * @param name what the mission calls it
 * @param note the note every reader of the mission sees
 * @param unknown the fields nobody asked for
 */
public record MissionRouteCreateRequest(
    @NotNull @Min(0) Long routesVersion,
    @Nullable @Valid RouteBase source,
    @Nullable UUID savedRouteId,
    @Nullable UUID unitRouteId,
    @Schema(
            description =
                "The code; case, hyphens and spaces do not count, I and L read as 1, O as 0.",
            example = "R7KQ-2M9X-PD")
        @Nullable
        String shareCode,
    @Nullable @Size(min = 1, max = RouteRequestLimits.MAX_SHIPS) List<@NotNull UUID> fleet,
    @NotBlank @Size(max = RouteLabel.MAX_NAME) String name,
    @Nullable @Size(max = RouteLabel.MAX_NOTE) String note,
    @JsonAnySetter @Schema(hidden = true) @Nullable @Size(max = 0) Map<String, Object> unknown) {

  /** Strips both texts. */
  public MissionRouteCreateRequest {
    name = RouteLabel.name(name);
    note = RouteLabel.note(note);
  }

  /**
   * Whether the request names one route.
   *
   * @return {@code true} with exactly one source
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "A mission route has exactly one source")
  public boolean isOneSource() {
    return Stream.of(source, savedRouteId, unitRouteId, shareCode).filter(Objects::nonNull).count()
        == 1;
  }

  /**
   * Whether a fleet comes only with a route that was computed for it.
   *
   * @return {@code true} without a fleet, or with a computed route and each unit once
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "Only a computed route brings a fleet, each mission unit once")
  public boolean isFleetOfComputedRoute() {
    return fleet == null || (source != null && FleetUnits.areAllDifferent(fleet));
  }

  /**
   * Leaves the share code and the free texts out.
   *
   * @return the counter only
   */
  @Override
  public String toString() {
    return "MissionRouteCreateRequest[routesVersion=" + routesVersion + "]";
  }
}
