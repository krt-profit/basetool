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

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.kernel.DtoConstraints;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Asks for the cargo of a given stop order (REQ-TRADE-044, block 1).
 *
 * @param edit the route
 * @param mode what happens to the base's cargo, planned anew when left out; every other mode needs
 *     a base
 * @param taken the alternatives to add, only with {@link RouteCargoMode#ADD} and required there
 */
public record RouteReplanRequest(
    @NotNull @Valid RouteEdit edit,
    RouteCargoMode mode,
    @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED)
        List<@NotNull @Valid RouteTakenTrade> taken) {

  /** Copies the list and fills in what the request leaves out. */
  public RouteReplanRequest {
    mode = mode == null ? RouteCargoMode.REPLAN : mode;
    taken = taken == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(taken));
  }

  /**
   * Whether alternatives come with the mode that adds them, and only there.
   *
   * @return {@code true} when both or neither are given
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "Taken alternatives and the mode ADD go together")
  public boolean isTakenAsAsked() {
    return taken.isEmpty() == (mode != RouteCargoMode.ADD);
  }
}
