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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.shared;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteLabel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Shares a computed or a saved route. The server takes the route from there; a body that brings
 * anything of its own is refused (REQ-TRADE-087).
 *
 * @param source the job and the route in it, or {@code null} for a saved route
 * @param savedRouteId a saved route of the caller, or {@code null} for a computed one
 * @param name what recipients read
 * @param unknown the fields nobody asked for
 */
public record SharedRouteCreateRequest(
    @Nullable @Valid RouteBase source,
    @Nullable UUID savedRouteId,
    @NotBlank @Size(max = RouteLabel.MAX_NAME) String name,
    @JsonAnySetter @Schema(hidden = true) @Nullable @Size(max = 0) Map<String, Object> unknown) {

  /** Strips the name. */
  public SharedRouteCreateRequest {
    name = RouteLabel.name(name);
  }

  /**
   * Whether the request names one route.
   *
   * @return {@code true} with either a computed or a saved route
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "A share is made from either a computed or a saved route")
  public boolean isOneSource() {
    return (source == null) != (savedRouteId == null);
  }
}
