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
import de.greluc.krt.profit.basetool.backend.kernel.DtoConstraints;
import de.greluc.krt.profit.basetool.backend.kernel.RequestSets;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Searches the best routes for a fleet of the mission; nothing is stored (REQ-TRADE-101).
 *
 * @param fleet the units that fly
 * @param routeId the mission route whose request and stop times count, or {@code null} for a fresh
 *     form's and the caller's own stop times
 * @param pinnedTerminalIds the stops of that route that keep their position while better ones are
 *     searched around them (REQ-TRADE-058); without any the whole route is searched anew
 */
public record MissionRouteSearchRequest(
    @NotNull @Size(min = 1, max = RouteRequestLimits.MAX_SHIPS)
        List<@NotNull @Valid MissionFleetEntry> fleet,
    @Nullable UUID routeId,
    @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED) Set<@NotNull UUID> pinnedTerminalIds) {

  /** Copies the pinned stops; without any there are none. */
  public MissionRouteSearchRequest {
    pinnedTerminalIds = RequestSets.copyOr(pinnedTerminalIds, Set.of());
  }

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

  /**
   * Whether there is a route to pin stops of.
   *
   * @return {@code true} with a route or without a pinned stop
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "Only the stops of a mission route can be pinned")
  public boolean isPinnedOnRoute() {
    return pinnedTerminalIds.isEmpty() || routeId != null;
  }
}
